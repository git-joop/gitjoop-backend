package com.gitjoop.acceptance.analyze;

import static org.assertj.core.api.Assertions.assertThat;

import com.gitjoop.acceptance.support.FakeGitHubClient.RepoResponse;
import com.gitjoop.acceptance.support.FakeLlmClient.Behavior;
import com.gitjoop.acceptance.support.TrendingFixtures;
import com.gitjoop.batch.analyze.LlmRequest;
import com.gitjoop.batch.collect.TrendingItem;
import com.gitjoop.core.intro.DetailDoc;
import com.gitjoop.core.intro.DetailDocJson;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * TE-005: 소개 분량 판정(F-019 중 "모두 전체 소개"), AI 입력의 변화·릴리스(F-021, F-022), AI 분석 입력·출력(F-023,
 * planning/03 §4.4). 전날 소개한 레포도 오늘 다시 받아 전체 소개로 분석되는지 본다(gitjoop-docs#41).
 */
class AnalysisInputAcceptanceTest extends DetailAnalyzeAcceptanceTest {

    private static final JsonMapper JSON = JsonMapper.builder().build();

    private static final Instant BEFORE_D1 = Instant.parse("2026-11-20T00:00:00Z");
    /** D1 05:00 KST 이후, D2 05:00 KST 이전. */
    private static final Instant BETWEEN = Instant.parse("2026-11-24T12:00:00Z");

    // ── F-019 ────────────────────────────────────────────────

    @Test
    void F019_F023_소개_대상_10개가_모두_AI_분석을_거쳐_전체_소개로_저장된다() {
        respondWithValidJson();

        long runId = runDay(D1);

        assertThat(llm.requests()).hasSize(10);
        assertThat(introductions(runId).values()).hasSize(10).allSatisfy(r -> {
            assertThat(r.get("planned_volume")).isEqualTo("FULL");
            assertThat(r.get("volume")).isEqualTo("FULL");
            assertThat(r.get("short_reason")).isNull();
            assertThat(r.get("analysis_status")).isEqualTo("DONE");
        });
    }

    @Test
    void F019_F021_F023_전날_소개한_레포도_오늘_다시_받아_같은_전체_소개_형식으로_분석된다() {
        respondWithValidJson();
        long d1 = runDay(D1);
        assertThat(introductions(d1).values())
                .allSatisfy(r -> assertThat(r.get("volume")).isEqualTo("FULL"));
        List<LlmRequest> d1Requests = llm.requests();
        llm.reset();
        respondWithValidJson();

        long d2 = runDay(D2); // 같은 25개 → 같은 탑10

        assertThat(llm.requests()).hasSize(10);
        for (int rank = 1; rank <= 10; rank++) {
            assertThat(requestsFor(rank)).as("%s 요청", repo(rank)).hasSize(1);
        }
        assertThat(llm.requests()).allSatisfy(r -> {
            assertThat(r.systemPrompt()).isEqualTo(d1Requests.getFirst().systemPrompt());
            assertThat(r.jsonSchema()).isEqualTo(d1Requests.getFirst().jsonSchema());
            assertThat(r.jsonSchema()).doesNotContain("changeSummary");
        });
        assertThat(introductions(d2).values()).allSatisfy(r -> {
            assertThat(r.get("volume")).isEqualTo("FULL");
            assertThat(r.get("analysis_status")).isEqualTo("DONE");
            assertThat(r.get("hook")).isNotNull();
        });
    }

    // ── F-021, F-022, F-023: 입력 ────────────────────────────────

    @Test
    void F022_F023_직전_상세_수집_기록이_없으면_변화_없이_최근_릴리스_3개가_입력에_들어간다() {
        givenRepo(
                repo(1),
                RepoResponse.of(repo(1))
                        .withReadme("# repo1\n\nREADME 본문 하나")
                        .withReleases(List.of(
                                release("v1.0.0", Instant.parse("2026-11-01T00:00:00Z")),
                                release("v1.1.0", Instant.parse("2026-11-05T00:00:00Z")),
                                release("v1.2.0", Instant.parse("2026-11-10T00:00:00Z")),
                                release("v1.3.0", Instant.parse("2026-11-15T00:00:00Z")))));
        respondWithValidJson();

        runDay(D1);

        String prompt = requestsFor(1).getFirst().userPrompt();
        assertThat(prompt)
                .contains("README 본문 하나")
                .contains("### v1.3.0")
                .contains("### v1.2.0")
                .contains("### v1.1.0")
                .contains("릴리스 노트 v1.3.0")
                .doesNotContain("v1.0.0")
                .doesNotContain("README 바뀐 부분")
                .doesNotContain("CHANGELOG 추가분");
    }

    @Test
    void F021_F022_F023_전날_소개한_레포의_README_바뀐_부분_CHANGELOG_추가분_새_릴리스가_입력에_들어간다() {
        givenRepo(
                repo(1),
                RepoResponse.of(repo(1))
                        .withReadme("# repo1\n\n설치 방법\n")
                        .withChangelog("# Changelog\n\n## 1.0.0\n- 첫 버전\n")
                        .withReleases(List.of(release("v1.0.0", BEFORE_D1))));
        respondWithValidJson();
        runDay(D1);
        llm.reset();
        respondWithValidJson();
        givenRepo(
                repo(1),
                RepoResponse.of(repo(1))
                        .withReadme("# repo1\n\n설치 방법\n\n브라우저 확장 지원\n")
                        .withChangelog("# Changelog\n\n## 2.0.0\n- 브라우저 확장 추가\n\n## 1.0.0\n- 첫 버전\n")
                        .withReleases(List.of(release("v2.0.0", BETWEEN), release("v1.0.0", BEFORE_D1))));

        long d2 = runDay(D2);

        assertThat(requestsFor(1)).hasSize(1);
        String prompt = requestsFor(1).getFirst().userPrompt();
        assertThat(prompt)
                .contains("README 바뀐 부분")
                .contains("+브라우저 확장 지원")
                .contains("CHANGELOG 추가분")
                .contains("- 브라우저 확장 추가")
                .contains("### v2.0.0")
                .contains("릴리스 노트 v2.0.0")
                .doesNotContain("### v1.0.0");
        // 근거 ID로 셋 다 쓸 수 있다
        assertThat(prompt).contains("- release:v2.0.0\n").contains("- readme\n").contains("- changelog\n");
        assertThat(introduction(d2, 1)).containsEntry("volume", "FULL").containsEntry("analysis_status", "DONE");
    }

    @Test
    void F023_레포_기본_정보로_순위와_순위_변화가_들어가고_첫_성공_수집한_날은_순위_변화가_없다() {
        respondWithValidJson();
        runDay(D1);
        String first = requestsFor(3).getFirst().userPrompt();
        assertThat(first)
                .contains("- 오늘 순위: 3위")
                .contains("- 직전 순위: 없음")
                .doesNotContain("순위 변화: ▲")
                .doesNotContain("순위 변화: ▼");
        llm.reset();
        respondWithValidJson();

        // D2: 3위였던 레포가 1위로
        List<TrendingItem> items = new ArrayList<>(TrendingFixtures.normal());
        items.set(0, TrendingFixtures.item(1, repo(3)));
        items.set(2, TrendingFixtures.item(3, repo(1)));
        long d2 = collectAndSelect(D2, items);
        detailStep.run(d2);
        analyzeStep.run(d2);

        String second = llm.requests().stream()
                .filter(r -> r.userPrompt().contains("- 이름: " + repo(3) + "\n"))
                .findFirst()
                .orElseThrow()
                .userPrompt();
        assertThat(second)
                .contains("- 오늘 순위: 1위")
                .contains("- 직전 순위: 3위")
                .contains("▲2")
                .contains("- 설명: Description of " + repo(3))
                .contains("- 오늘 받은 스타:")
                .contains("- 총 스타:")
                .contains("- GitHub 생성일: 2026-01-01");
    }

    @Test
    void F023_모든_요청에_reason을_요청하고_연속_탑10_일수는_입력에_없다() {
        respondWithValidJson();
        runDay(D1);
        llm.reset();
        respondWithValidJson();
        runDay(D2); // 이틀 연속 탑10인 레포들

        assertThat(llm.requests()).hasSize(10).allSatisfy(r -> {
            JsonNode schema = JSON.readTree(r.jsonSchema());
            assertThat(schema.get("properties").has("reason")).isTrue();
            List<String> required = new ArrayList<>();
            schema.get("required").forEach(n -> required.add(n.asString()));
            assertThat(required).contains("reason");
            assertThat(r.systemPrompt()).contains("reason");
            String all = r.systemPrompt() + "\n" + r.userPrompt();
            assertThat(all).doesNotContain("연속").doesNotContain("streak").doesNotContain("오늘 처음 탑10");
        });
    }

    // ── F-023: 출력 저장 ─────────────────────────────────────────

    @Test
    void F023_출력_필드와_토큰_비용을_저장한다() {
        givenRepo(repo(1), RepoResponse.of(repo(1)).withReleases(List.of(release("v1.0.0", BEFORE_D1))));
        llm.defaultBehavior(Behavior.success(validJson(null)));
        llm.forPrompt(
                promptKey(1),
                Behavior.success(validJson("v1.0.0에서 브라우저 확장이 생겼어요.", "release:v1.0.0"))
                        .withTokens(2_000, 1_000));

        long runId = runDay(D1);

        Map<String, Object> intro = introduction(runId, 1);
        assertThat(intro)
                .containsEntry("hook", "생긴 지 6일 된 신인이 단숨에 1위로")
                .containsEntry("one_liner", "회의록을 AI가 대신 정리해 주는 도구예요.")
                .containsEntry("easy_explanation", "회의를 녹음해 두면 할 일을 뽑아 줘요.")
                .containsEntry("reason", "v1.0.0에서 브라우저 확장이 생겼어요.")
                .containsEntry("evidence_ids", "[\"release:v1.0.0\"]")
                .containsEntry("detail", null)
                .containsEntry("input_tokens", 2_000)
                .containsEntry("output_tokens", 1_000);
        // 단가 입력 $4·출력 $20 / 100만 토큰 (application.yml)
        assertThat(((BigDecimal) intro.get("cost_usd"))).isEqualByComparingTo("0.028");
        assertThat(intro.get("analyzed_at")).isNotNull();
        assertThat(DetailDocJson.read((String) intro.get("detail_doc")))
                .contains(new DetailDoc(List.of(new DetailDoc.Section("어떤 프로젝트인가요", List.of("자세한 분석이에요."), null))));
    }

    @Test
    void F023_입력에_없는_근거는_저장되지_않고_걸러서_근거가_없으면_reason은_null이다() {
        givenRepo(repo(1), RepoResponse.of(repo(1)).withReleases(List.of(release("v1.0.0", BEFORE_D1))));
        respondWithValidJson();
        // 첫날이라 README 바뀐 부분·CHANGELOG 추가분이 없다 → readme·changelog는 허용되지 않음
        llm.forPrompt(
                promptKey(1),
                Behavior.success(validJson(
                        "이유 1",
                        "readme",
                        "release:v9.9.9",
                        "release:v1.0.0",
                        "changelog",
                        "release:v1.0.0",
                        "issue:12")));
        llm.forPrompt(promptKey(2), Behavior.success(validJson("이유 2", "readme")));

        long runId = runDay(D1);

        assertThat(introduction(runId, 1))
                .containsEntry("reason", "이유 1")
                .containsEntry("evidence_ids", "[\"release:v1.0.0\"]");
        Map<String, Object> second = introduction(runId, 2);
        assertThat(second.get("reason")).isNull();
        assertThat((String) second.get("evidence_ids")).doesNotContain("readme");
        assertThat(second).containsEntry("volume", "FULL");
    }

    @Test
    void F023_F026_같은_날_다시_분석해도_전체_소개를_다시_요청하지_않는다() {
        respondWithValidJson();
        long runId = runDay(D1);

        analyzeStep.run(runId);

        assertThat(llm.requests()).hasSize(10);
        assertThat(IntStream.rangeClosed(1, 10)
                        .mapToLong(r -> requestsFor(r).size())
                        .max()
                        .orElseThrow())
                .isEqualTo(1);
    }
}
