package com.gitjoop.acceptance.analyze;

import static org.assertj.core.api.Assertions.assertThat;

import com.gitjoop.acceptance.support.FakeGitHubClient.RepoResponse;
import com.gitjoop.acceptance.support.FakeLlmClient.Behavior;
import com.gitjoop.batch.analyze.AnalysisPrompt;
import com.gitjoop.batch.analyze.LlmRequest;
import com.gitjoop.core.port.AdminBatchPort;
import com.gitjoop.core.port.AdminPrompt;
import com.gitjoop.core.port.ReanalyzeResult;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * BE-080: 다시 돌아온 레포의 AI 입력(F-021, F-022)과 변화 없는 다시 돌아온 레포(02-architecture.md §2.5 "4단계 다시 돌아온 소개").
 * BE-079가 "둘째 날 AI 요청 없음"으로 바꾼 F021·F022 확인을 다시 돌아온 레포로 되살린다(gitjoop-docs#242).
 *
 * <p>첫날(12/1) 탑10 10개가 모두 처음 들어와 전체 소개되고 그날 메일이 나간다. 둘째 날(12/2) 같은 탑10은 계속 있는 레포다.
 * 그 뒤 수집이 없어 마지막으로 탑10에 있던 날(12/2)에서 11일 지난 12/13에 같은 탑10이 다시 들어온다(다시 돌아온 레포).
 */
class ReturnedRepoAcceptanceTest extends DetailAnalyzeAcceptanceTest {

    private static final LocalDate FIRST_DAY = LocalDate.of(2026, 12, 1);
    private static final LocalDate STAY_DAY = LocalDate.of(2026, 12, 2);
    private static final LocalDate RETURN_DAY = LocalDate.of(2026, 12, 13);

    private static final String README_FIRST = "# repo1\n\n설치 방법\n";
    private static final String README_LATER = "# repo1\n\n설치 방법\n\n브라우저 확장 지원\n";
    private static final String CHANGELOG_FIRST = "# Changelog\n\n## 1.0.0\n- 첫 버전\n";
    private static final String CHANGELOG_LATER = "# Changelog\n\n## 2.0.0\n- 브라우저 확장 추가\n\n## 1.0.0\n- 첫 버전\n";

    private static final String RETURN_JSON = """
            {"hook": "브라우저 확장을 들고 탑10에 돌아왔어요",
             "reason": "마지막 소개 뒤 브라우저 확장이 생겼어요.",
             "evidenceIds": ["release:v3.0.0", "readme", "changelog"]}
            """;

    private static final String FIRST_ONE_LINER = "회의록을 AI가 대신 정리해 주는 도구예요.";

    @Autowired
    private AdminBatchPort admin;

    /** 12/1 처음 소개(공개), 12/2 계속 있는 레포(1위만 README·CHANGELOG가 바뀌고 v2.0.0), 12/13 다시 돌아옴(v3.0.0). */
    private long returnDay() {
        givenRepo(
                repo(1),
                RepoResponse.of(repo(1))
                        .withReadme(README_FIRST)
                        .withChangelog(CHANGELOG_FIRST)
                        .withReleases(List.of(release("v1.0.0", Instant.parse("2026-11-20T00:00:00Z")))));
        respondWithValidJson();
        long first = runDay(FIRST_DAY);
        assertThat(introductions(first).values())
                .allSatisfy(r -> assertThat(r.get("volume")).isEqualTo("FULL"));
        sent(first);

        givenRepo(
                repo(1),
                RepoResponse.of(repo(1))
                        .withReadme(README_LATER)
                        .withChangelog(CHANGELOG_LATER)
                        .withReleases(List.of(
                                release("v2.0.0", Instant.parse("2026-12-01T12:00:00Z")),
                                release("v1.0.0", Instant.parse("2026-11-20T00:00:00Z")))));
        llm.reset();
        long stay = runDay(STAY_DAY);
        assertThat(llm.requests()).as("계속 있는 레포는 AI 요청이 없다").isEmpty();
        assertThat(introductions(stay).values()).allSatisfy(r -> {
            assertThat(r.get("volume")).isEqualTo("LINE");
            assertThat(r.get("analysis_status")).isEqualTo("NOT_REQUIRED");
        });
        sent(stay);

        givenRepo(
                repo(1),
                RepoResponse.of(repo(1))
                        .withReadme(README_LATER)
                        .withChangelog(CHANGELOG_LATER)
                        .withReleases(List.of(
                                release("v3.0.0", Instant.parse("2026-12-10T00:00:00Z")),
                                release("v2.0.0", Instant.parse("2026-12-01T12:00:00Z")),
                                release("v1.0.0", Instant.parse("2026-11-20T00:00:00Z")))));
        llm.reset();
        llm.forPrompt(promptKey(1), Behavior.success(RETURN_JSON));
        return runDay(RETURN_DAY);
    }

    private void sent(long runId) {
        jdbc.update("update daily_run set status = 'SENT' where id = ?", runId);
    }

    @Test
    void F021_F022_다시_돌아온_레포의_AI_입력은_첫날_수집과_비교한_변화와_그_뒤_릴리스이고_다시_돌아온_소개_형식이다() {
        long returned = returnDay();

        assertThat(requestsFor(1)).hasSize(1);
        LlmRequest request = requestsFor(1).getFirst();
        assertThat(request.systemPrompt()).isEqualTo(AnalysisPrompt.RETURN_SYSTEM_PROMPT);
        assertThat(request.jsonSchema()).isEqualTo(AnalysisPrompt.RETURN_JSON_SCHEMA);
        assertThat(request.userPrompt())
                .contains("- 마지막 소개일: 2026-12-01")
                .contains("<readme_diff>")
                .contains("+브라우저 확장 지원")
                .contains("<changelog_added>")
                .contains("- 브라우저 확장 추가")
                .contains("### v3.0.0")
                .contains("### v2.0.0")
                .doesNotContain("v1.0.0");
        // 12/2(계속 있던 날) 수집과 비교했다면 README·CHANGELOG는 같아 바뀐 부분이 없다
        assertThat(detailSnapshot(returned, repo(1)))
                .containsEntry("readme_diff", null)
                .containsEntry("changelog_added", null);

        Map<String, Object> row = introduction(returned, 1);
        assertThat(row)
                .containsEntry("planned_volume", "RETURN")
                .containsEntry("volume", "RETURN")
                .containsEntry("analysis_status", "DONE")
                .containsEntry("hook", "브라우저 확장을 들고 탑10에 돌아왔어요")
                .containsEntry("reason", "마지막 소개 뒤 브라우저 확장이 생겼어요.")
                .containsEntry("one_liner", FIRST_ONE_LINER)
                .containsEntry("easy_explanation", null)
                .containsEntry("detail_doc", null);
        assertThat(jdbc.queryForObject(
                        "select entry_kind from introduction where run_id = ? and rank = 1", String.class, returned))
                .isEqualTo("RETURNED");
    }

    @Test
    void F021_F022_변화가_없게_준비한_다시_돌아온_레포는_AI_요청이_없고_NO_CHANGE다() {
        long returned = returnDay();

        assertThat(llm.requests()).as("변화가 있는 1위 레포만 요청").hasSize(1);
        for (int rank = 2; rank <= 10; rank++) {
            assertThat(requestsFor(rank)).as("%s 요청", repo(rank)).isEmpty();
            assertThat(introduction(returned, rank))
                    .as(repo(rank))
                    .containsEntry("planned_volume", "RETURN")
                    .containsEntry("volume", "RETURN")
                    .containsEntry("analysis_status", "NO_CHANGE")
                    .containsEntry("short_reason", null)
                    .containsEntry("hook", null)
                    .containsEntry("reason", null)
                    .containsEntry("one_liner", FIRST_ONE_LINER)
                    .containsEntry("cost_usd", null);
        }
    }

    @Test
    void F038_다시_분석은_계속_있는_레포와_변화_없는_다시_돌아온_레포가_대상이_아니고_A4는_다시_돌아온_소개_프롬프트다() {
        long returned = returnDay();
        sent(returned);
        llm.reset();
        llm.forPrompt(promptKey(1), Behavior.success(RETURN_JSON.replace("브라우저 확장을 들고", "다시 분석한")));

        assertThat(admin.reanalyze(STAY_DAY, repo(1))).isEqualTo(ReanalyzeResult.NOT_ANALYZABLE);
        assertThat(admin.reanalyze(RETURN_DAY, repo(2))).isEqualTo(ReanalyzeResult.NOT_ANALYZABLE);
        assertThat(llm.requests()).as("대상이 아니면 AI 호출 없음").isEmpty();
        assertThat(admin.analysisInput(STAY_DAY, repo(1))).isEmpty();
        assertThat(admin.analysisInput(RETURN_DAY, repo(2))).isEmpty();
        AdminPrompt input = admin.analysisInput(RETURN_DAY, repo(1)).orElseThrow();
        assertThat(input.systemPrompt()).isEqualTo(AnalysisPrompt.RETURN_SYSTEM_PROMPT);
        assertThat(input.userPrompt()).contains(promptKey(1), "- 마지막 소개일: 2026-12-01", "+브라우저 확장 지원");

        assertThat(admin.reanalyze(RETURN_DAY, repo(1))).isEqualTo(ReanalyzeResult.DONE);

        assertThat(llm.requests()).singleElement().satisfies(r -> {
            assertThat(r.systemPrompt()).isEqualTo(AnalysisPrompt.RETURN_SYSTEM_PROMPT);
            assertThat(r.userPrompt()).isEqualTo(input.userPrompt());
        });
        assertThat(introduction(returned, 1))
                .containsEntry("volume", "RETURN")
                .containsEntry("hook", "다시 분석한 탑10에 돌아왔어요");
    }
}
