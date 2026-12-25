package com.gitjoop.acceptance.analyze;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

import com.gitjoop.acceptance.support.FakeGitHubClient.RepoResponse;
import com.gitjoop.acceptance.support.FakeLlmClient.Behavior;
import com.gitjoop.acceptance.support.TestData;
import com.gitjoop.batch.detail.GitHubRelease;
import com.gitjoop.batch.send.PrepareStep;
import com.gitjoop.batch.send.SendStep;
import com.gitjoop.mail.send.OutgoingMail;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Collectors;
import org.assertj.core.api.SoftAssertions;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MvcResult;

/**
 * TE-030: 소개 글 형식 보강(F-051, F-023, F-040, F-041, F-038, DEC-46, DEC-13).
 *
 * <p>프롬프트 문장은 BE-108의 단위 테스트가 본다. 여기서는 사용자 메시지에 서버가 넣는 값(릴리스 나이, 허용 근거)과 저장 결과를 화면에서
 * 본다. 이유와 근거 문구는 날짜별 상세(W9), "최근에 바뀐 점"은 레포 상세(W10)에서 본다(DEC-50, gitjoop-docs#336).
 *
 * <p>그날은 11/24이고 탑10이 모두 처음 수집한 레포다. {@link #V2}는 KST로 11/10 0시(14일 전), {@link #V1}은 그 1초 전인
 * 11/9(15일 전)에 나왔다.
 */
@DisplayName("F-051 릴리스 14일 근거 기준과 소개 글 형식")
class ReleaseEvidenceAcceptanceTest extends DetailAnalyzeAcceptanceTest {

    private static final GitHubRelease V2 = release("v2", Instant.parse("2026-11-09T15:00:00Z"));
    private static final GitHubRelease V1 = release("v1", Instant.parse("2026-11-09T14:59:59Z"));

    /** 릴리스 v2·v1이 있고 AI가 v1만 근거로 고른 레포. */
    private static final int ONLY_OLD_CHOSEN = 1;
    /** 릴리스 v2·v1이 있고 AI가 둘 다 고른 레포. */
    private static final int BOTH_CHOSEN = 2;
    /** 15일 전 릴리스만 있는 레포. */
    private static final int ONLY_OLD_RELEASE = 3;
    /** 릴리스도 README·CHANGELOG 변화도 없는 레포. */
    private static final int NO_CHANGE = 4;

    private static final String REASON = "새 버전에서 검사 속도가 빨라졌어요.";
    private static final String OVERVIEW = "코드를 검사하는 도구예요.";
    private static final String RECENT = "11월 초에 나온 버전에서 설정 파일이 하나로 줄었어요.";
    private static final String RECENT_AGAIN = "다시 분석한 최근 변화예요.";
    private static final String RECENT_HEADING = "최근에 바뀐 점";

    @Autowired
    private PrepareStep prepareStep;

    @Autowired
    private SendStep sendStep;

    @Test
    @DisplayName("F-051: AI 입력의 릴리스 머리줄에 KST 기준 며칠 전인지가 있고, 허용 근거에는 14일 전 v2만 있다")
    void 릴리스_머리줄에_나이가_있고_14일_이내_릴리스만_허용_근거다() {
        publishDay();

        for (int rank : List.of(ONLY_OLD_CHOSEN, BOTH_CHOSEN)) {
            String prompt = onlyPrompt(rank);
            assertThat(releaseHeaders(prompt))
                    .as(repo(rank))
                    .containsExactly("### v2 (2026-11-10, 오늘 기준 14일 전)", "### v1 (2026-11-09, 오늘 기준 15일 전)");
            assertThat(allowedEvidence(prompt)).as(repo(rank)).containsExactly("release:v2");
        }
        assertThat(releaseHeaders(onlyPrompt(ONLY_OLD_RELEASE))).containsExactly("### v1 (2026-11-09, 오늘 기준 15일 전)");
        assertThat(allowedEvidence(onlyPrompt(ONLY_OLD_RELEASE))).isEmpty();
    }

    @Test
    @DisplayName("F-051, DEC-13: AI가 15일 전 릴리스만 고르면 W9에 이유와 근거가 없고, 14일 전 릴리스와 함께 고르면 근거는 v2 하나다")
    void 오래된_릴리스만_고른_소개는_이유가_없고_함께_고르면_근거는_v2뿐이다() throws Exception {
        long runId = publishDay();

        assertReasons(runId);
    }

    @Test
    @DisplayName("F-051, F-040: 오래된 릴리스만 있으면 이유는 없지만 W10에 최근에 바뀐 점이 있고, 변화가 없는 레포는 W10에 최근에 바뀐 점이 없다")
    void 오래된_릴리스도_최근에_바뀐_점에는_보이고_변화가_없으면_없다() throws Exception {
        publishDay();

        assertRecentChanges(RECENT);
    }

    @Test
    @DisplayName("F-051, F-038: 다음 날 다시 분석해도 그 소개의 날짜가 기준이라 AI 입력·이유·근거·최근에 바뀐 점이 그날과 같다")
    void 다음_날_다시_분석해도_그날_기준으로_같은_결과다() throws Exception {
        long runId = publishDay();
        List<Integer> ranks = List.of(ONLY_OLD_CHOSEN, BOTH_CHOSEN, ONLY_OLD_RELEASE, NO_CHANGE);
        List<String> promptsOfDay = ranks.stream().map(this::onlyPrompt).toList();
        clock.set(D2, TestData.COLLECT_TIME);
        llm.reset();
        respond(RECENT_AGAIN);

        for (int rank : ranks) {
            MvcResult result = postOnAdminPort("/admin/runs/" + D1 + "/repos/" + repo(rank) + "/reanalyze");
            assertThat(result.getResponse().getRedirectedUrl())
                    .as("%s 다시 분석", repo(rank))
                    .contains("notice=REANALYZED");
        }

        assertThat(ranks.stream().map(this::onlyPrompt).toList())
                .as("다시 분석의 AI 입력")
                .isEqualTo(promptsOfDay);
        assertReasons(runId);
        assertRecentChanges(RECENT_AGAIN);
    }

    @Test
    @DisplayName("F-051: 다시 돌아온 레포는 14일 기준이 없어 마지막 소개일 이후 30일 전 릴리스가 근거로 남는다")
    void 다시_돌아온_레포는_30일_전_릴리스도_근거다() throws Exception {
        LocalDate firstDay = LocalDate.of(2026, 11, 20);
        LocalDate returnDay = LocalDate.of(2026, 12, 25);
        respondWithValidJson();
        publish(runDay(firstDay));
        givenRepo(
                repo(1),
                RepoResponse.of(repo(1)).withReleases(List.of(release("v3", Instant.parse("2026-11-25T00:00:00Z")))));
        llm.reset();
        llm.forPrompt(promptKey(1), Behavior.success("""
                {"hook": "검사 속도가 빨라졌어요", "reason": "%s", "evidenceIds": ["release:v3"]}
                """.formatted(REASON)));

        long returned = runDay(returnDay);
        publish(returned);

        assertThat(introduction(returned, 1))
                .containsEntry("volume", "RETURN")
                .containsEntry("analysis_status", "DONE")
                .containsEntry("reason", REASON);
        String prompt = onlyPrompt(1);
        assertThat(releaseHeaders(prompt)).containsExactly("### v3 (2026-11-25, 오늘 기준 30일 전)");
        assertThat(allowedEvidence(prompt)).containsExactly("release:v3");
        Element item = dayItem(open("/archive/" + returnDay), 1);
        assertThat(item.select(".intro-reason h4").eachText()).containsExactly("그동안 바뀐 점");
        assertThat(item.select(".intro-reason p").eachText()).containsExactly(REASON, "근거: v3 릴리스 (11/25)");
    }

    @Test
    @DisplayName("F-051, F-023: 길이 기준을 넘긴 label 30자·hook 45자·oneLiner 60자도 전체 소개로 잘리지 않고 보인다")
    void 길이를_넘긴_글도_전체_소개로_그대로_보인다() throws Exception {
        String label = textOf(30);
        String hook = textOf(45);
        String oneLiner = textOf(60);
        respondWithValidJson();
        llm.forPrompt(promptKey(1), Behavior.success(json(hook, label, oneLiner, RECENT)));

        long runId = runDay(D1);
        OutgoingMail mail = sendDailyMail(runId);
        publish(runId);

        assertThat(introduction(runId, 1)).containsEntry("volume", "FULL").containsEntry("analysis_status", "DONE");
        Document day = open("/archive/" + D1);
        Element item = dayItem(day, 1);
        SoftAssertions soft = new SoftAssertions();
        soft.assertThat(day.select("nav.digest-contents a[href=#" + anchor(1) + "] .digest-contents__label")
                        .eachText())
                .as("W9 목차 이름")
                .containsExactly(label);
        soft.assertThat(item.select(".card__hook").eachText()).as("W9 제목").containsExactly(hook);
        soft.assertThat(Jsoup.parse(mail.html()).select("p").eachText())
                .as("정기 메일 HTML의 한 줄 소개 (W9는 쉬운 설명이 있으면 그리지 않음)")
                .contains(oneLiner);
        soft.assertThat(mail.text().lines().map(String::strip))
                .as("정기 메일 텍스트의 한 줄 소개")
                .contains(oneLiner);
        soft.assertThat(open("/repos/" + repo(1)).select("h1").eachText())
                .as("W10 제목")
                .containsExactly(hook);
        soft.assertAll();
    }

    // ── 준비 ───────────────────────────────────────────────────

    private long publishDay() {
        for (int rank : List.of(ONLY_OLD_CHOSEN, BOTH_CHOSEN)) {
            givenRepo(repo(rank), RepoResponse.of(repo(rank)).withReleases(List.of(V2, V1)));
        }
        givenRepo(
                repo(ONLY_OLD_RELEASE), RepoResponse.of(repo(ONLY_OLD_RELEASE)).withReleases(List.of(V1)));
        givenRepo(repo(NO_CHANGE), RepoResponse.of(repo(NO_CHANGE)));
        respond(RECENT);
        long runId = runDay(D1);
        publish(runId);
        return runId;
    }

    /** 네 레포 모두 이유와 "최근에 바뀐 점"을 보내고, 고른 근거만 다르다. */
    private void respond(String recentChanges) {
        respondWithValidJson();
        llm.forPrompt(promptKey(ONLY_OLD_CHOSEN), response(recentChanges, "release:v1"));
        llm.forPrompt(promptKey(BOTH_CHOSEN), response(recentChanges, "release:v2", "release:v1"));
        llm.forPrompt(promptKey(ONLY_OLD_RELEASE), response(recentChanges, "release:v1"));
        llm.forPrompt(promptKey(NO_CHANGE), response(recentChanges, "release:v1"));
    }

    private static Behavior response(String recentChanges, String... evidenceIds) {
        return Behavior.success(json("코드를 대신 검사해 줘요", "코드 검사 도구", "코드를 검사하는 도구예요", recentChanges, evidenceIds));
    }

    private static String json(
            String hook, String label, String oneLiner, String recentChanges, String... evidenceIds) {
        String ids = Arrays.stream(evidenceIds).map(id -> "\"" + id + "\"").collect(Collectors.joining(", "));
        return """
                {"hook": "%s", "label": "%s", "oneLiner": "%s", "easyExplanation": "쉬운 설명이에요.",
                 "reason": "%s", "evidenceIds": [%s],
                 "detail": {"overview": {"paragraphs": ["%s"], "flow": null}, "sections": [],
                            "recentChanges": {"paragraphs": ["%s"]}, "notes": null}}
                """.formatted(hook, label, oneLiner, REASON, ids, OVERVIEW, recentChanges);
    }

    private void publish(long runId) {
        jdbc.update("update daily_run set status = 'SENT' where id = ?", runId);
    }

    /** 미리보기를 끈 날로 메일 준비·발송을 돌리고 구독자에게 간 정기 메일 1통을 돌려준다. */
    private OutgoingMail sendDailyMail(long runId) {
        String subscriber = "reader@example.com";
        data.activeSubscriber(subscriber);
        jdbc.update("update daily_run set preview = false where id = ?", runId);
        prepareStep.run(runId);
        assertThat(sendStep.run(runId).sent()).as("정기 메일 발송 수").isEqualTo(1);
        assertThat(mailSender.sentTo(subscriber)).hasSize(1);
        return mailSender.sentTo(subscriber).getFirst().mail();
    }

    /** 끝 글자가 다른 글자라 잘리면 드러나는 {@code length}자 글. */
    private static String textOf(int length) {
        return "가".repeat(length - 1) + "끝";
    }

    // ── AI 입력 ─────────────────────────────────────────────────

    private String onlyPrompt(int rank) {
        assertThat(requestsFor(rank)).as("%s AI 요청", repo(rank)).hasSize(1);
        return requestsFor(rank).getFirst().userPrompt();
    }

    private static List<String> releaseHeaders(String prompt) {
        return prompt.lines().filter(line -> line.startsWith("### ")).toList();
    }

    /** "근거 ID로 쓸 수 있는 값" 절에 적힌 근거 ID. */
    private static List<String> allowedEvidence(String prompt) {
        String title = "## 근거 ID로 쓸 수 있는 값\n";
        assertThat(prompt).contains(title);
        String section = prompt.substring(prompt.indexOf(title) + title.length());
        return section.lines()
                .takeWhile(line -> !line.startsWith("## "))
                .filter(line -> line.matches("- (release:|readme|changelog).*"))
                .map(line -> line.substring(2))
                .toList();
    }

    // ── 화면 ───────────────────────────────────────────────────

    private void assertReasons(long runId) throws Exception {
        Document day = open("/archive/" + D1);
        SoftAssertions soft = new SoftAssertions();
        for (int rank : List.of(ONLY_OLD_CHOSEN, ONLY_OLD_RELEASE, NO_CHANGE)) {
            soft.assertThat(introduction(runId, rank))
                    .as(repo(rank))
                    .containsEntry("volume", "FULL")
                    .containsEntry("reason", null);
            soft.assertThat(dayItem(day, rank).text())
                    .as("W9 %s", repo(rank))
                    .contains("코드를 대신 검사해 줘요")
                    .doesNotContain("왜 주목받나요?", "근거:", REASON);
        }
        Element both = dayItem(day, BOTH_CHOSEN);
        soft.assertThat(both.select(".intro-reason h4").eachText()).containsExactly("왜 주목받나요?");
        soft.assertThat(both.select(".intro-reason p").eachText()).containsExactly(REASON, "근거: v2 릴리스 (11/10)");
        soft.assertAll();
    }

    private void assertRecentChanges(String recentChanges) throws Exception {
        Element onlyOld = repoDetail(ONLY_OLD_RELEASE);
        Element noChange = repoDetail(NO_CHANGE);
        SoftAssertions soft = new SoftAssertions();
        soft.assertThat(sectionTitles(onlyOld)).as("오래된 릴리스만").containsExactly("어떤 프로젝트인가요", RECENT_HEADING);
        soft.assertThat(onlyOld.select(".detail-section p").eachText()).containsExactly(OVERVIEW, recentChanges);
        soft.assertThat(sectionTitles(noChange)).as("변화 없음").containsExactly("어떤 프로젝트인가요");
        soft.assertThat(noChange.select(".detail-section p").eachText()).containsExactly(OVERVIEW);
        soft.assertThat(noChange.text()).doesNotContain(RECENT_HEADING, recentChanges);
        soft.assertAll();
    }

    /** W10에 있는 그 레포의 자세한 분석. 없으면 실패한다. */
    private Element repoDetail(int rank) throws Exception {
        List<Element> details = open("/repos/" + repo(rank)).select("details.intro-detail");
        assertThat(details).as("W10 %s 자세한 분석", repo(rank)).hasSize(1);
        return details.getFirst();
    }

    private static List<String> sectionTitles(Element detail) {
        return detail.select(".detail-section h4 span:not(.detail-section__num)")
                .eachText();
    }

    private static Element dayItem(Document day, int rank) {
        Element item = day.getElementById(anchor(rank));
        assertThat(item).as("W9 %s 항목", repo(rank)).isNotNull();
        return item;
    }

    private static String anchor(int rank) {
        return repo(rank).replace("/", "--");
    }

    private Document open(String path) throws Exception {
        MvcResult result = mvc.perform(get(path)).andReturn();
        assertThat(result.getResponse().getStatus()).as("%s 상태", path).isEqualTo(200);
        return Jsoup.parse(result.getResponse().getContentAsString(StandardCharsets.UTF_8));
    }
}
