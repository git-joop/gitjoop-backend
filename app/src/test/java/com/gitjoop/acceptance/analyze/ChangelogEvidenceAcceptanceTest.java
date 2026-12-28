package com.gitjoop.acceptance.analyze;

import static com.gitjoop.acceptance.support.MultiDayRunner.list;
import static com.gitjoop.acceptance.support.MultiDayRunner.names;
import static com.gitjoop.acceptance.support.MultiDayRunner.promptKey;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

import com.gitjoop.acceptance.support.AcceptanceTest;
import com.gitjoop.acceptance.support.FakeGitHubClient.RepoResponse;
import com.gitjoop.acceptance.support.FakeLlmClient.Behavior;
import com.gitjoop.acceptance.support.MultiDayRunner;
import com.gitjoop.batch.analyze.AnalysisPrompt;
import com.gitjoop.batch.llm.LlmRequest;
import com.gitjoop.batch.schedule.DailyBatchRunner;
import java.nio.charset.StandardCharsets;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MvcResult;

/**
 * TE-031: 처음 들어온 레포의 AI 입력에 드는 CHANGELOG 최근 항목(F-052, F-022, F-023, F-040, F-041, F-038, DEC-47, DEC-13).
 *
 * <p>하루는 {@link MultiDayRunner}가 실제 하루 배치로 돌린다. 날짜 형식별 읽기는 BE-110의 단위 테스트가 보고, 여기서는 대표 형식
 * 하나로 AI 입력부터 화면까지 본다. 이유와 근거 문구는 날짜별 상세(W9), "최근에 바뀐 점"은 레포 상세(W10)에서 본다(DEC-50,
 * gitjoop-docs#336).
 *
 * <p>DEC-51부터 전체 소개의 이유는 비슷한 도구와 다른 점이라 근거 ID가 없다. 최근 항목은 AI 입력과 "최근에 바뀐 점"에만 쓰인다.
 * 릴리스가 있는 레포는 없다.
 */
@DisplayName("F-052 CHANGELOG 최근 항목")
class ChangelogEvidenceAcceptanceTest extends AcceptanceTest {

    private static final LocalDate DAY_BEFORE = LocalDate.of(2026, 12, 24);
    private static final LocalDate DAY = LocalDate.of(2026, 12, 25);
    private static final LocalDate NEXT_DAY = LocalDate.of(2026, 12, 26);

    private static final String BODY_14_DAYS = "브라우저 확장 추가";
    private static final String BODY_15_DAYS = "설정 파일 형식 변경";
    private static final String BODY_NO_DATE = "첫 공개 버전";

    private static final String OLD_CHANGELOG = """
            ## [2.0.0] - 2026-12-10
            - %s

            ## 1.9.0
            - %s
            """.formatted(BODY_15_DAYS, BODY_NO_DATE);

    private static final String OLD_ONLY_CHANGELOG = "# Changelog\n\n" + OLD_CHANGELOG;

    private static final String CHANGELOG = """
            # Changelog

            ## [2.1.0] - 2026-12-11
            - %s

            """.formatted(BODY_14_DAYS) + OLD_CHANGELOG;

    private static final List<String> TOP10 = names("fresh", "n", 10);

    /** {@link #CHANGELOG}가 있는 레포. */
    private static final String RECENT_ENTRY = TOP10.get(0);

    private static final String NO_CHANGELOG = TOP10.get(2);
    /** 14일 이내 항목이 없는 레포. */
    private static final String ONLY_OLD_ENTRIES = TOP10.get(3);
    /** 처음 들어왔지만 전날의 상세 수집 기록이 있는 레포. 그 뒤 2.1.0이 더해졌다. */
    private static final String HAS_PREVIOUS_DETAIL = TOP10.get(4);

    private static final String ENTRY_SECTION = "## CHANGELOG 최근 항목";
    private static final String ENTRY_TAG = "<changelog_entry>";
    private static final String ENTRY_HEADER = "### 2.1.0 (2026-12-11, 오늘 기준 14일 전)";
    private static final String EVIDENCE_IDS = "근거 ID";

    private static final String REASON = "설치하지 않고 브라우저에서 바로 써요.";
    private static final String REASON_AGAIN = "다시 분석해서 쓴 이유예요.";
    private static final String EASY = "브라우저에서 바로 쓰는 도구예요.";
    private static final String OVERVIEW = "웹 문서를 정리하는 도구예요.";
    private static final String RECENT = "12월 11일에 브라우저 확장이 더해졌어요.";
    private static final String RECENT_LABEL = "2.1.0 (12/11)";
    private static final String OVERVIEW_HEADING = "어떤 프로젝트인가요";
    private static final String FEATURE_HEADING = "이렇게 써요";
    private static final String FEATURE = "명령 하나로 시작해요";
    private static final String RECENT_HEADING = "최근에 바뀐 점";

    @Autowired
    private DailyBatchRunner runner;

    private MultiDayRunner days;

    @BeforeEach
    void multiDayRunner() {
        days = new MultiDayRunner(clock, trending, github, llm, mailSender, runner, jdbc);
    }

    @Test
    @DisplayName("F-052: 14일 전 항목만 며칠 전인지와 함께 AI 입력에 있고, 15일 전·날짜 없는 항목과 근거 ID 절은 없다")
    void 처음_들어온_레포의_AI_입력에는_14일_이내_항목만_있다() {
        runDay();

        String message = messageFor(RECENT_ENTRY);

        assertThat(message)
                .contains(ENTRY_SECTION, ENTRY_TAG, BODY_14_DAYS)
                .containsOnlyOnce(ENTRY_HEADER)
                .doesNotContain("2.0.0", "1.9.0", BODY_15_DAYS, BODY_NO_DATE, EVIDENCE_IDS, "changelog:");
    }

    @Test
    @DisplayName("F-052, F-040: 최근 항목이 있으면 W9에 근거 줄 없는 이유가, W10 자세한 분석에 최근에 바뀐 점이 보인다")
    void 최근_항목이_있으면_이유와_최근에_바뀐_점이_보인다() throws Exception {
        runDay();

        assertReason(RECENT_ENTRY, REASON);
        assertRecentChangesShown(RECENT_ENTRY);
    }

    @Test
    @DisplayName("F-052, F-040: CHANGELOG가 없거나 14일 이내 항목이 없으면 AI 입력에 최근 항목이 없고, 전체 소개에 이유는 있지만 최근에 바뀐 점이 없다")
    void 최근_항목이_없는_레포는_최근에_바뀐_점_없이_전체_소개된다() throws Exception {
        runDay();

        for (String repo : List.of(NO_CHANGELOG, ONLY_OLD_ENTRIES)) {
            String message = messageFor(repo);
            assertThat(message)
                    .as(repo)
                    .doesNotContain(ENTRY_SECTION, ENTRY_TAG, "2.0.0", "1.9.0", BODY_15_DAYS, BODY_NO_DATE);
            assertThat(message).as(repo).contains("\n- 쓰지 않음: ").doesNotContain(EVIDENCE_IDS);
            assertReason(repo, REASON);
            Element detail = detailOnRepoPage(repo);
            assertThat(detail.text()).as("%s W10 자세한 분석", repo).doesNotContain(RECENT_HEADING, RECENT);
        }
    }

    @Test
    @DisplayName("F-052, F-022: 직전 상세 수집이 있는 처음 들어온 레포의 AI 입력에는 최근 항목이 없고 추가분만 있다")
    void 직전_상세_수집이_있으면_추가분만_있다() {
        runDay();

        String message = messageFor(HAS_PREVIOUS_DETAIL);

        assertThat(message)
                .contains("## CHANGELOG 추가분", "<changelog_added>", BODY_14_DAYS)
                .doesNotContain(ENTRY_SECTION, ENTRY_TAG, BODY_15_DAYS, BODY_NO_DATE, EVIDENCE_IDS);
    }

    @Test
    @DisplayName("F-052, F-038: 다음 날 다시 분석해도 그 소개의 날짜가 기준이라 14일 전 항목이 AI 입력에 남는다")
    void 다음_날_다시_분석해도_14일_전_항목이_입력에_있다() throws Exception {
        runDay();
        String messageOfDay = messageFor(RECENT_ENTRY);
        clock.set(NEXT_DAY, LocalTime.of(10, 0));
        llm.reset();
        llm.forPrompt(promptKey(RECENT_ENTRY), Behavior.success(analysis(REASON_AGAIN)));

        MvcResult result = postOnAdminPort("/admin/runs/" + DAY + "/repos/" + RECENT_ENTRY + "/reanalyze");

        assertThat(result.getResponse().getRedirectedUrl()).contains("notice=REANALYZED");
        assertThat(messageFor(RECENT_ENTRY)).contains(ENTRY_HEADER).isEqualTo(messageOfDay);
        assertReason(RECENT_ENTRY, REASON_AGAIN);
        assertRecentChangesShown(RECENT_ENTRY);
    }

    // ── 준비 ───────────────────────────────────────────────────

    /** 12/24은 다른 탑10으로, 12/25은 {@link #TOP10}으로 하루 배치를 돌린다. 12/25 탑10은 모두 처음 들어온 레포다. */
    private void runDay() {
        days.runDay(DAY_BEFORE, list(names("earlier", "e", 10)));
        previousDetail(HAS_PREVIOUS_DETAIL, OLD_ONLY_CHANGELOG);

        days.prepare(list(TOP10));
        givenChangelog(RECENT_ENTRY, CHANGELOG);
        givenChangelog(ONLY_OLD_ENTRIES, OLD_ONLY_CHANGELOG);
        givenChangelog(HAS_PREVIOUS_DETAIL, CHANGELOG);
        for (String repo : List.of(RECENT_ENTRY, NO_CHANGELOG, ONLY_OLD_ENTRIES)) {
            llm.forPrompt(promptKey(repo), Behavior.success(analysis(REASON)));
        }
        days.run(DAY);
    }

    private void givenChangelog(String repo, String changelog) {
        github.givenRepo(repo, RepoResponse.of(repo).withChangelog(changelog));
    }

    /** 탑10이 아니었던 레포에 전날의 성공한 상세 수집 기록을 넣는다(탑10이었으면 처음 들어온 레포가 아니다). */
    private void previousDetail(String repo, String changelog) {
        Long repoId = data.repo(repo, DAY_BEFORE).getId();
        jdbc.update(
                "insert into repo_detail_snapshot (repo_id, run_id, scope, success, readme, changelog, fetched_at)"
                        + " select ?, id, 'FULL', true, ?, ?, ? from daily_run where run_date = ?",
                repoId,
                RepoResponse.of(repo).readme(),
                changelog,
                Timestamp.from(clock.instant()),
                DAY_BEFORE);
    }

    private static String analysis(String reason) {
        return """
                {"hook": "브라우저에서 바로 정리해요", "label": "문서 정리", "oneLiner": "웹 문서 정리 도구예요.",
                 "easyExplanation": "%s", "reason": "%s",
                 "detail": {"overview": ["%s"], "sections": [{"title":"이렇게 써요","blocks":[{"type":"paragraph","text":"명령 하나로 시작해요"}]}], "extras": [],
                            "recentChanges": [{"version": "2.1.0", "date": "2026-12-11", "items": ["%s"]}], "who":[], "notes": []}}
                """.formatted(EASY, reason, OVERVIEW, RECENT);
    }

    // ── AI 입력 ─────────────────────────────────────────────────

    private static boolean isAnalysis(LlmRequest request) {
        return request.systemPrompt().equals(AnalysisPrompt.SYSTEM_PROMPT);
    }

    /** 그 레포의 AI 분석 요청 1건의 사용자 메시지. */
    private String messageFor(String repo) {
        List<String> messages = llm.requests().stream()
                .filter(ChangelogEvidenceAcceptanceTest::isAnalysis)
                .map(LlmRequest::userPrompt)
                .filter(m -> m.contains(promptKey(repo)))
                .toList();
        assertThat(messages).as("%s AI 분석 요청", repo).hasSize(1);
        return messages.getFirst();
    }

    // ── 화면 ───────────────────────────────────────────────────

    private Document open(String path) throws Exception {
        MvcResult result = mvc.perform(get(path)).andReturn();
        assertThat(result.getResponse().getStatus()).as(path).isEqualTo(200);
        return Jsoup.parse(result.getResponse().getContentAsString(StandardCharsets.UTF_8));
    }

    /** W9에서 그 레포의 항목. */
    private Element itemOnDayPage(String repo) throws Exception {
        Element item = open("/archive/" + DAY).getElementById(repo.replace("/", "--"));
        assertThat(item).as("W9의 %s", repo).isNotNull();
        return item;
    }

    private void assertReason(String repo, String reason) throws Exception {
        assertThat(days.introduction(DAY, repo))
                .as(repo)
                .containsEntry("volume", "FULL")
                .containsEntry("analysis_status", "DONE");
        Element item = itemOnDayPage(repo);
        assertThat(item.select(".intro-easy p").eachText())
                .as("%s W9 쉬운 설명", repo)
                .containsExactly(EASY);
        assertThat(item.select(".intro-reason h4").eachText()).containsExactly("왜 주목받나요?");
        assertThat(item.select(".intro-reason p").eachText())
                .as("%s W9 이유만 있고 근거 줄은 없다", repo)
                .containsExactly(reason);
    }

    /** W10의 자세한 분석. 새 형식의 첫 소제목과 글이 있는 것까지 확인한다. */
    private Element detailOnRepoPage(String repo) throws Exception {
        Element detail = open("/repos/" + repo).selectFirst("section.repo-intro > .detail-body");
        assertThat(detail).as("%s W10 자세한 분석", repo).isNotNull();
        assertThat(detail.select(".detail-section h3").eachText())
                .as("%s W10 소제목", repo)
                .contains(OVERVIEW_HEADING);
        assertThat(detail.select(".detail-section p").eachText()).contains(OVERVIEW);
        return detail;
    }

    private void assertRecentChangesShown(String repo) throws Exception {
        Element detail = detailOnRepoPage(repo);
        assertThat(detail.select(".detail-section h3").eachText())
                .containsExactly(OVERVIEW_HEADING, FEATURE_HEADING, RECENT_HEADING);
        assertThat(detail.select(".detail-section p").eachText()).containsExactly(OVERVIEW, FEATURE, RECENT_LABEL);
        assertThat(detail.select(".detail-section li").eachText()).containsExactly(RECENT);
    }
}
