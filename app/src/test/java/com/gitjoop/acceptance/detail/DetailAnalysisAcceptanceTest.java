package com.gitjoop.acceptance.detail;

import static org.assertj.core.api.Assertions.assertThat;

import com.gitjoop.acceptance.support.FakeGitHubClient.RepoResponse;
import com.gitjoop.acceptance.support.FakeLlmClient.Behavior;
import com.gitjoop.batch.llm.LlmRequest;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * TE-013 1·2: 자세한 분석 새 형식의 AI 요청(F-040, planning/03 §4.6)과 상세 수집 → 분석 흐름으로 저장된 {@code detail_doc}
 * (02-architecture.md §6.6 ①~④).
 */
class DetailAnalysisAcceptanceTest extends DetailFormatAcceptanceSupport {

    private static final JsonMapper JSON = JsonMapper.builder().build();

    /** 시스템 프롬프트에 있어야 하는 §4.6 규칙 문구 (BE-043 수용 기준). */
    private static final List<String> RULE_PHRASES = List.of(
            "어떤 프로젝트인가요",
            "최근에 바뀐 점",
            "누구에게 맞나요",
            "알아 둘 점",
            "이런 것도 돼요",
            "2~4개",
            "3문장 이하",
            "**굵게**",
            "`명령어·파일 이름`",
            "3~5단계",
            "나누되 줄이지 마",
            "KST");

    @Test
    @DisplayName(
            "F-040 요청: 분석 단계가 보낸 모든 요청의 시스템 프롬프트에 §4.6 규칙 문구가 있고, 스키마의 detail은 overview·sections·extras·recentChanges·who·notes 객체다")
    void requestCarriesDetailRulesAndObjectSchema() {
        givenDefaultRepos();
        llm.defaultBehavior(Behavior.success(RICH_RESPONSE));

        collectToAnalyze(D1);

        assertThat(llm.requests()).as("탑10 레포마다 AI 요청 1번").hasSize(10);
        for (LlmRequest request : llm.requests()) {
            for (String phrase : RULE_PHRASES) {
                assertThat(request.systemPrompt())
                        .as("시스템 프롬프트에 §4.6 규칙 문구 \"%s\"", phrase)
                        .contains(phrase);
            }
            JsonNode detail =
                    JSON.readTree(request.jsonSchema()).get("properties").get("detail");
            assertThat(detail).as("스키마에 properties.detail이 있다").isNotNull();
            assertThat(detail.get("type").asString()).as("스키마의 detail 타입").isEqualTo("object");
            assertThat(names(detail.get("properties").propertyNames()))
                    .as("스키마의 detail 칸")
                    .containsExactly("overview", "sections", "extras", "recentChanges", "who", "notes");
            assertThat(names(detail.get("required").values()))
                    .as("스키마의 detail 필수 칸")
                    .containsExactlyInAnyOrder("overview", "sections", "extras", "recentChanges", "who", "notes");
        }
    }

    @Test
    @DisplayName(
            "F-040 저장: 첫 소제목은 \"어떤 프로젝트인가요\"이고, 변화 없는 레포는 응답에 recentChanges가 있어도 \"최근에 바뀐 점\"이 없으며, 새 릴리스가 있는 레포는 있다")
    void savedDetailDocKeepsRecentChangesOnlyWhenInputChanged() {
        givenDefaultRepos();
        llm.defaultBehavior(Behavior.success(RICH_RESPONSE));
        // D1 탑10은 D2와 겹치지 않게 두고(겹치면 D2에 계속 있는 레포 한 줄이라 AI 요청이 없음), 1·2위 레포의 D1 상세 수집만 넣는다
        long d1 = collectEarlierDayToAnalyze(D1);
        previousDetail(d1, 1);
        previousDetail(d1, 2);
        // 다음 날 1위만 새 릴리스(D1 05:00 KST 이후 발행). 2위는 README·CHANGELOG·릴리스가 어제와 같다
        github.givenRepo(
                repo(1),
                RepoResponse.of(repo(1))
                        .withReleases(List.of(release("v2.0.0", Instant.parse("2026-11-24T12:00:00Z")))));
        llm.reset();
        llm.defaultBehavior(Behavior.success(RICH_RESPONSE));

        long d2 = collectToAnalyze(D2);

        assertThat(userPromptFor(2))
                .as("변화 없는 레포의 사용자 메시지는 \"최근에 바뀐 점\"을 쓰지 않음으로 알린다")
                .contains("- 쓰지 않음");
        assertThat(userPromptFor(1))
                .as("새 릴리스가 있는 레포의 사용자 메시지는 \"최근에 바뀐 점\"을 쓸 수 있음으로 알린다")
                .contains("- 쓸 수 있음");
        assertThat(savedHeadings(d2, 2))
                .as("직전 기록이 있고 변화가 없는 레포(%s): recentChanges가 응답에 있어도 저장하지 않는다", repo(2))
                .containsExactly(FIRST_HEADING, MIDDLE_WITH_FLOW, MIDDLE_PLAIN, WHO_HEADING, NOTES_HEADING);
        assertThat(savedHeadings(d2, 1))
                .as("새 릴리스가 있는 레포(%s): \"최근에 바뀐 점\"을 저장한다", repo(1))
                .containsExactly(
                        FIRST_HEADING, MIDDLE_WITH_FLOW, MIDDLE_PLAIN, RECENT_HEADING, WHO_HEADING, NOTES_HEADING);
        assertThat(introColumn(d2, 1, "detail"))
                .as("새 행의 이전 줄글 칸 detail은 비어 있다")
                .isNull();
    }

    private String userPromptFor(int rank) {
        List<String> prompts = llm.requests().stream()
                .map(LlmRequest::userPrompt)
                .filter(p -> p.contains(promptKey(rank)))
                .toList();
        assertThat(prompts).as("%s에 간 AI 요청", repo(rank)).hasSize(1);
        return prompts.getFirst();
    }

    private static List<String> names(Iterable<?> values) {
        List<String> names = new ArrayList<>();
        for (Object value : values) {
            names.add(value instanceof JsonNode node ? node.asString() : value.toString());
        }
        return names;
    }
}
