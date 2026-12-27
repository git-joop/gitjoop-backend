package com.gitjoop.acceptance.repoarchive;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

import com.gitjoop.acceptance.support.FakeLlmClient.Behavior;
import com.gitjoop.batch.describe.DescribeJob;
import com.gitjoop.batch.llm.LlmRequest;
import com.gitjoop.core.describe.DescriptionCategory;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MvcResult;

/**
 * TE-029: 레포 설명 AI 호출의 거절 시 다시 요청 (DEC-45, F-049, 02-architecture.md §2.7 ②·§4.1·§6.5, BE-109).
 * 레포 설명 작업({@link DescribeJob})을 가짜 AI 응답으로 돌리고, W10({@code /repos/{owner}/{name}})과 A7
 * ({@code /admin/repos/{owner}/{name}}) 호출 기록 표를 렌더링된 HTML로 본다.
 *
 * <p>설정 단가(application.yml): 주 모델 $4/$20, 다시 요청 모델 $5/$25 (100만 토큰당 입력/출력), 하루 한도 $5.
 */
class RepoDescriptionRefusalAcceptanceTest extends RepoArchiveAcceptanceSupport {

    private static final LocalDate DAY = LocalDate.of(2026, 11, 20);
    private static final String MAIN = "claude-opus-5-5";
    private static final String FALLBACK = "claude-opus-4-8";
    private static final String FALLBACK_SUFFIX = " (거절 뒤 다시 요청)";
    private static final String EXPLANATION = "사이버 보안 분류기가 이 요청을 막았어요";

    /** A7 호출 기록 한 줄: 종류 · 상태 · 모델 · 실패 이유 · 거절 줄(없으면 null). */
    record CallRow(String kind, String status, String model, String failureReason, String refusal) {}

    private DescribeJob.Summary runJob() {
        clock.set(DAY, LocalTime.of(8, 30));
        return describeJob(DAY).run().orElseThrow();
    }

    /** A7 호출 기록 표의 줄, 화면 순서대로(최신순). */
    private List<CallRow> calls(String fullName) throws Exception {
        MvcResult result = getOnAdminPort("/admin/repos/" + fullName);
        assertThat(result.getResponse().getStatus()).isEqualTo(200);
        Document doc = Jsoup.parse(result.getResponse().getContentAsString(StandardCharsets.UTF_8));
        return doc.select("tr.call").stream()
                .map(tr -> {
                    List<Element> cells = tr.select("> td");
                    Element last = cells.get(6);
                    Element refusal = last.selectFirst("span.reason-detail");
                    Element failure = last.selectFirst("span:not(.reason-detail)");
                    return new CallRow(
                            cells.get(1).text(),
                            cells.get(2).text(),
                            cells.get(3).text(),
                            failure == null ? null : failure.text(),
                            refusal == null ? null : refusal.text());
                })
                .toList();
    }

    private static String summary(Page page) {
        return page.doc().selectFirst("meta[name=description]").attr("content");
    }

    @Test
    @DisplayName("레포 설명이 거절된 뒤 다시 요청이 성공하면 W10에 레포 설명이 보이고 A7에 거절 행과 '(거절 뒤 다시 요청)' 행이 보인다")
    void refusalThenFallbackCreatesDescription() throws Exception {
        String repo = "refused/once";
        publishDay(DAY, repo);
        llm.forPrompt(
                describePromptOf(repo),
                Behavior.refusal("cyber", EXPLANATION),
                Behavior.success(Description.of("다시 요청으로 쓴 레포 설명", DescriptionCategory.SECURITY)
                        .withFeatures(List.of("취약점 찾기", "보고서 만들기", "자동 고침"))
                        .json()));

        DescribeJob.Summary summary = runJob();

        assertThat(summary.created()).isEqualTo(1);
        assertThat(llm.requests())
                .extracting(LlmRequest::model)
                .containsExactly(LlmRequest.Model.MAIN, LlmRequest.Model.FALLBACK);
        assertThat(llm.requests().get(1)).isEqualTo(llm.requests().get(0).toFallback());

        Page page = open("/repos/" + repo);
        assertThat(page.status()).isEqualTo(200);
        assertThat(summary(page)).isEqualTo("다시 요청으로 쓴 레포 설명");
        assertThat(page.sectionTitles()).contains("설명 변경 내역");
        assertThat(adminDescription(repo).get("주요 기능")).containsExactly("취약점 찾기", "보고서 만들기", "자동 고침");

        List<CallRow> calls = calls(repo);
        assertThat(calls).hasSize(2);
        assertThat(calls)
                .filteredOn(c -> c.model().equals(MAIN))
                .singleElement()
                .satisfies(c -> {
                    assertThat(c.kind()).isEqualTo("새로 만들기");
                    assertThat(c.status()).isEqualTo("실패");
                    assertThat(c.failureReason()).isEqualTo(MAIN + " 거절(cyber)");
                    assertThat(c.refusal()).isEqualTo(MAIN + " 거절 · cyber · " + EXPLANATION);
                });
        assertThat(calls)
                .filteredOn(c -> c.model().equals(FALLBACK + FALLBACK_SUFFIX))
                .singleElement()
                .satisfies(c -> {
                    assertThat(c.kind()).isEqualTo("새로 만들기");
                    assertThat(c.status()).isEqualTo("성공");
                    assertThat(c.failureReason()).isNull();
                    assertThat(c.refusal()).isNull();
                });
    }

    @Test
    @DisplayName("주 모델·다시 요청 모델이 모두 분류 없이 거절하면 A7 두 행에 '{모델} 거절 · 분류 없음' 줄이 보이고 레포 설명은 없다")
    void bothRefuseWithoutCategory() throws Exception {
        String repo = "refused/twice";
        publishDay(DAY, repo);
        llm.forPrompt(describePromptOf(repo), Behavior.refusal(null, null), Behavior.refusal(null, null));

        DescribeJob.Summary summary = runJob();

        assertThat(summary.created()).isZero();
        assertThat(llm.requests())
                .extracting(LlmRequest::model)
                .containsExactly(LlmRequest.Model.MAIN, LlmRequest.Model.FALLBACK);
        assertThat(open("/repos/" + repo).sectionTitles()).doesNotContain("설명 변경 내역");

        assertThat(calls(repo))
                .extracting(CallRow::model, CallRow::refusal)
                .containsExactlyInAnyOrder(
                        tuple(MAIN, MAIN + " 거절 · 분류 없음"), tuple(FALLBACK + FALLBACK_SUFFIX, FALLBACK + " 거절 · 분류 없음"));
        assertThat(calls(repo))
                .filteredOn(c -> c.model().equals(FALLBACK + FALLBACK_SUFFIX))
                .singleElement()
                .satisfies(c ->
                        assertThat(c.failureReason()).isEqualTo(MAIN + " 거절(분류 없음) 뒤 " + FALLBACK + ": 거절(분류 없음)"));
    }

    @Test
    @DisplayName("주 모델의 거절 비용으로 하루 한도를 넘으면 다시 요청하지 않고, 한도로 미룬 다시 요청 행의 모델은 '" + "claude-opus-4-8 (거절 뒤 다시 요청)'이다")
    void refusalCostOverLimitDefersFallback() throws Exception {
        String repo = "refused/costly";
        publishDay(DAY, repo);
        // 분류 없는 거절이지만 출력 토큰이 있어(중간 거절) 청구된다: 1000 × $4 + 30만 × $20 = $6.004 > $5
        llm.forPrompt(
                describePromptOf(repo),
                Behavior.refusal(null, null).withTokens(1_000, 300_000),
                Behavior.success(
                        Description.of("불리면 안 되는 설명", DescriptionCategory.OTHER).json()));

        DescribeJob.Summary summary = runJob();

        assertThat(summary.created()).isZero();
        assertThat(llm.requests()).as("다시 요청 없음").extracting(LlmRequest::model).containsExactly(LlmRequest.Model.MAIN);
        assertThat(open("/repos/" + repo).sectionTitles()).doesNotContain("설명 변경 내역");

        List<CallRow> calls = calls(repo);
        assertThat(calls).extracting(CallRow::model).containsExactlyInAnyOrder(MAIN, FALLBACK + FALLBACK_SUFFIX);
        assertThat(calls)
                .filteredOn(c -> c.model().equals(MAIN))
                .singleElement()
                .satisfies(c -> assertThat(c.refusal()).isEqualTo(MAIN + " 거절 · 분류 없음"));
        assertThat(calls)
                .filteredOn(c -> c.model().equals(FALLBACK + FALLBACK_SUFFIX))
                .singleElement()
                .satisfies(c -> {
                    assertThat(c.status()).isEqualTo("한도로 미룸");
                    assertThat(c.refusal()).as("부르지 않았으므로 거절 줄 없음").isNull();
                    assertThat(c.failureReason()).isEqualTo(MAIN + " 거절(분류 없음) 뒤 비용 한도로 다시 요청하지 않음");
                });
    }
}
