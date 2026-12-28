package com.gitjoop.acceptance.repoarchive;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.AdditionalAnswers.delegatesTo;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;

import com.gitjoop.acceptance.support.FakeLlmClient.Behavior;
import com.gitjoop.batch.describe.DescribeJob;
import com.gitjoop.core.describe.DescriptionCallStatus;
import com.gitjoop.core.describe.DescriptionCategory;
import com.gitjoop.core.describe.RepoDescriptionCall;
import com.gitjoop.core.describe.RepoDescriptionCallRepository;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.test.web.servlet.MvcResult;

/**
 * TE-034: 레포 설명 작업에서 레포 하나의 저장 실패 (F-049, F-032, 02-architecture.md §2.7 ②, BE-116). 작업은 가짜 AI 응답으로 돌리고
 * W10과 관리 페이지 A6·A7을 렌더링된 HTML로 본다. 저장 실패는 그 레포의 성공 행을 저장할 때 예외를 던지는 저장소로 만든다.
 *
 * <p>호출마다 입력 10만·출력 1만 토큰이고 주 모델 단가가 $4/$20이라 $0.6이다.
 */
class RepoDescriptionIsolationAcceptanceTest extends RepoArchiveAcceptanceSupport {

    private static final LocalDate DAY = LocalDate.of(2026, 11, 20);
    private static final String BROKEN = "broken/first";
    private static final String SECOND = "fine/second";
    private static final String THIRD = "fine/third";

    /** A7 호출 기록 한 줄. */
    private record CallRow(String date, String kind, String status, String cost, String failureReason) {}

    @Test
    @DisplayName("F-049: 레포 1개의 저장이 실패해도 나머지는 만들어지고, 그 비용이 하루 AI 비용에 들어가며, A7에 실패 이유가 보이고, 다음 날 다시 만든다")
    void oneFailedSaveDoesNotStopOthers() throws Exception {
        publishDay(DAY, BROKEN, SECOND, THIRD);
        for (String repo : List.of(BROKEN, SECOND, THIRD)) {
            llm.forPrompt(
                    describePromptOf(repo),
                    Behavior.success(Description.of(repo + " 설명", DescriptionCategory.OTHER)
                                    .json())
                            .withTokens(100_000, 10_000));
        }
        clock.set(DAY, LocalTime.of(8, 30));
        assertThat(descriptionCalls.dailyAiCost(DAY)).isZero();

        DescribeJob.Summary first =
                describeJob(DAY, callsFailingFor(repoId(BROKEN))).run().orElseThrow();

        assertThat(first).isEqualTo(new DescribeJob.Summary(2, 0, 0, 1, 0));
        assertThat(llm.requests().getFirst().userPrompt()).as("실패한 레포가 맨 먼저").contains(describePromptOf(BROKEN));
        assertThat(hasDescription(BROKEN)).isFalse();
        assertThat(hasDescription(SECOND)).isTrue();
        assertThat(hasDescription(THIRD)).isTrue();
        assertThat(descriptionCalls.dailyAiCost(DAY)).as("$0.6 × 3").isEqualByComparingTo("1.8");
        assertThat(adminPage("/admin/repos").select(".actions .hint").text()).isEqualTo("오늘 저장소 설명 비용 $1.80");
        CallRow failed = new CallRow("11/20", "새로 만들기", "실패", "$0.60", "저장 실패: DataIntegrityViolationException");
        assertThat(calls(BROKEN)).containsExactly(failed);
        assertThat(calls(SECOND)).containsExactly(new CallRow("11/20", "새로 만들기", "성공", "$0.60", null));

        clock.set(DAY.plusDays(1), LocalTime.of(8, 30));
        DescribeJob.Summary next = describeJob(DAY).run().orElseThrow();

        assertThat(next).as("실패한 레포만 다시").isEqualTo(new DescribeJob.Summary(1, 0, 0, 0, 0));
        assertThat(llm.requestsContaining(describePromptOf(BROKEN))).isEqualTo(2);
        assertThat(llm.requests()).hasSize(4);
        assertThat(hasDescription(BROKEN)).isTrue();
        assertThat(calls(BROKEN)).containsExactly(new CallRow("11/21", "새로 만들기", "성공", "$0.60", null), failed);
    }

    /** 이 레포의 성공 행 저장만 실패하고 나머지는 앱의 저장소 그대로인 저장소. */
    private RepoDescriptionCallRepository callsFailingFor(long repoId) {
        RepoDescriptionCallRepository broken = mock(RepoDescriptionCallRepository.class, delegatesTo(descriptionCalls));
        doThrow(new DataIntegrityViolationException("인수 테스트"))
                .when(broken)
                .save(argThat((RepoDescriptionCall c) ->
                        c != null && c.getRepoId() == repoId && c.getStatus() == DescriptionCallStatus.OK));
        return broken;
    }

    /** 레포 설명이 있는지. A7 판 목록에 현재 판이 있으면 있다. W10은 레포 설명이 있든 없든 열린다. */
    private boolean hasDescription(String repo) throws Exception {
        assertThat(open("/repos/" + repo).status()).isEqualTo(200);
        return adminVersions(repo).stream().anyMatch(VersionRow::current);
    }

    private Document adminPage(String path) throws Exception {
        MvcResult result = getOnAdminPort(path);
        assertThat(result.getResponse().getStatus()).isEqualTo(200);
        return Jsoup.parse(result.getResponse().getContentAsString(StandardCharsets.UTF_8));
    }

    /** A7 호출 기록 표의 줄, 화면 순서대로(최신순). */
    private List<CallRow> calls(String repo) throws Exception {
        return adminPage("/admin/repos/" + repo).select("tr.call").stream()
                .map(tr -> tr.select("> td"))
                .map(td -> new CallRow(
                        td.get(0).text(),
                        td.get(1).text(),
                        td.get(2).text(),
                        td.get(5).text(),
                        td.get(6).text().isEmpty() ? null : td.get(6).text()))
                .toList();
    }
}
