package com.gitjoop.acceptance.repoarchive;

import static com.gitjoop.acceptance.support.MultiDayRunner.OPERATOR;
import static com.gitjoop.acceptance.support.MultiDayRunner.list;
import static com.gitjoop.acceptance.support.MultiDayRunner.names;
import static com.gitjoop.acceptance.support.MultiDayRunner.promptKey;
import static com.gitjoop.acceptance.support.MultiDayRunner.returnAnalysis;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import com.gitjoop.acceptance.support.FakeGitHubClient.RepoResponse;
import com.gitjoop.acceptance.support.FakeLlmClient.Behavior;
import com.gitjoop.acceptance.support.FakeRepoInfoClient;
import com.gitjoop.acceptance.support.MailLinks;
import com.gitjoop.acceptance.support.MultiDayRunner;
import com.gitjoop.acceptance.support.RecordingMailSender.SentMail;
import com.gitjoop.batch.detail.GitHubRelease;
import com.gitjoop.batch.schedule.DailyBatchRunner;
import com.gitjoop.core.config.CoreConfiguration;
import com.gitjoop.core.describe.DescriptionCategory;
import com.gitjoop.mail.send.OutgoingMail;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Element;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * TE-035: 메일·날짜별 상세(W9)에서 레포 상세(W10)로 가는 링크와 소개한 날 고르기 (F-012, F-013, F-041, F-042, F-048, DEC-50).
 *
 * <p>하루는 {@link MultiDayRunner}가 실제 하루 배치로 돌린다. 메일의 주소는 글자로 만들지 않고 메일 HTML·텍스트에서 뽑아 연다. 소개 글은 레포와
 * 날짜마다 다르게({@link Article}) 두어 다른 날 글이 나오면 실패한다. 레포 상세 주소에는 {@code #}이 없다(DEC-51, TE-036).
 *
 * <pre>
 * 날짜   {@link #A}      {@link #B}·{@link #B_PLAIN}   {@link #C}                {@link #HIDDEN}
 * 12/8                             전체 소개 (발송 못 함)
 * 12/17                                                    전체 소개 (발송 못 함)
 * 12/18  전체 소개   짧은 소개     다시 돌아온 전체 소개     계속 있음
 * 12/19  계속 있음   계속 있음     계속 있음
 * 12/20  계속 있음
 * 12/28  돌아온 소개               돌아온 소개
 * </pre>
 *
 * 12/8이 공개되지 않아 12/18의 C는 마지막 소개일이 없는 다시 돌아온 레포, 곧 전체 소개다. C의 전체 소개를 2번으로 만드는 테스트는 그 뒤
 * {@link #publishFirstDayOfC}로 12/8을 공개된 날로 바꾼다.
 */
class RepoDayLinkAcceptanceTest extends RepoArchiveAcceptanceSupport {

    private static final LocalDate DEC_8 = LocalDate.of(2026, 12, 8);
    private static final LocalDate DEC_17 = LocalDate.of(2026, 12, 17);
    private static final LocalDate DEC_18 = LocalDate.of(2026, 12, 18);
    private static final LocalDate DEC_19 = LocalDate.of(2026, 12, 19);
    private static final LocalDate DEC_20 = LocalDate.of(2026, 12, 20);
    private static final LocalDate DEC_28 = LocalDate.of(2026, 12, 28);
    private static final List<LocalDate> ALL_DAYS = List.of(DEC_8, DEC_17, DEC_18, DEC_19, DEC_20, DEC_28);
    private static final List<LocalDate> PUBLIC_DAYS = List.of(DEC_18, DEC_19, DEC_20, DEC_28);

    private static final String A = "day/alpha";
    /** 짧은 소개만 있고 레포 설명이 있는 레포. */
    private static final String B = "day/bravo";
    /** 짧은 소개만 있고 레포 설명이 없는 레포. */
    private static final String B_PLAIN = "day/plain";

    private static final String C = "day/charlie";
    /** 처음 소개된 날의 메일이 나가지 못한 레포. */
    private static final String HIDDEN = "day/hidden";
    /** {@link #C}와 분류가 같은 레포. */
    private static final String PEER = "day/peer";

    private static final String SUMMARY_B = "브라보를 한 문장으로 적은 설명이에요.";

    private static final String DETAIL_LABEL = "자세한 분석 보기";
    private static final String REPO_LABEL = "저장소 보기";
    private static final Pattern TEXT_LINK =
            Pattern.compile("(?m)^\\s*(\\S.*): (" + Pattern.quote(MailLinks.BASE_URL) + "/repos/\\S+)$");
    private static final Pattern DATED = Pattern.compile("/repos/([^/]+/[^/?]+)\\?date=(\\d{4}-\\d{2}-\\d{2})");

    /** 레포 상세 링크: 글자와 메일·화면에 실린 주소 그대로. */
    private record Link(String label, String url) {

        String path() {
            assertThat(url).startsWith(MailLinks.BASE_URL + "/").doesNotContain("#");
            return url.substring(MailLinks.BASE_URL.length());
        }
    }

    /** 그날 그 레포의 소개 글 네 가지. 모두 날짜와 레포가 들어 있어 다른 글과 겹치지 않는다. */
    private record Article(String hook, String easy, String reason, String detail) {

        static Article of(String fullName, LocalDate date) {
            String who = fullName.substring(fullName.indexOf('/') + 1) + " " + date;
            return new Article(who + " 제목", who + " 쉬운 글", who + " 주목 이유", who + " 자세한 글");
        }

        List<String> all() {
            return List.of(hook, easy, reason, detail);
        }

        String json() {
            return """
                    {"hook":"%s","label":"이름","oneLiner":"한 줄 소개","easyExplanation":"%s","reason":"%s",
                     "detail":{"overview":["%s"],"sections":[{"title":"이렇게 써요","blocks":[{"type":"paragraph","text":"명령 하나로 시작해요"}]}],"extras":[],"recentChanges":[],"who":[],"notes":[]}}
                    """.formatted(hook, easy, reason, detail);
        }
    }

    @Autowired
    private DailyBatchRunner runner;

    private MultiDayRunner days;

    /** 공개된 날마다 그날 정기 메일과, 그날 구독한 사람의 환영 메일. */
    private final Map<LocalDate, List<OutgoingMail>> mails = new LinkedHashMap<>();

    @BeforeEach
    void runDays() throws Exception {
        days = new MultiDayRunner(clock, trending, github, llm, mailSender, runner, jdbc);

        missedDay(DEC_8, C);
        missedDay(DEC_17, HIDDEN);

        prepare(DEC_18, A, B, C, HIDDEN, PEER, B_PLAIN);
        llm.forPrompt(promptKey(B), Behavior.success("{}").withFail(true));
        llm.forPrompt(promptKey(B_PLAIN), Behavior.success("{}").withFail(true));
        publish(DEC_18);
        assertIntro(DEC_18, A, "FIRST", "FULL");
        assertIntro(DEC_18, B, "FIRST", "SHORT");
        assertIntro(DEC_18, B_PLAIN, "FIRST", "SHORT");
        assertIntro(DEC_18, C, "RETURNED", "FULL");
        assertIntro(DEC_18, HIDDEN, "STAYING", "LINE");
        describe();

        prepare(DEC_19, B, A, B_PLAIN, C);
        publish(DEC_19);
        for (String repo : List.of(A, B, B_PLAIN, C)) {
            assertIntro(DEC_19, repo, "STAYING", "LINE");
        }

        prepare(DEC_20, A);
        publish(DEC_20);
        assertIntro(DEC_20, A, "STAYING", "LINE");

        prepare(DEC_28, C, A);
        for (String repo : List.of(A, C)) {
            Article article = Article.of(repo, DEC_28);
            llm.forPrompt(
                    promptKey(repo),
                    Behavior.success(returnAnalysis(article.hook(), article.reason(), "release:" + tag(DEC_28))));
        }
        publish(DEC_28);
        assertIntro(DEC_28, A, "RETURNED", "RETURN");
        assertIntro(DEC_28, C, "RETURNED", "RETURN");
    }

    // ── 메일의 링크 ──────────────────────────────────────────────

    @Test
    @DisplayName("DEC-50, F-042: 메일의 링크는 그날 기준 가장 최근 전체 소개 날짜를 가리키고, 정기·환영 메일의 HTML·텍스트가 같다")
    void mailLinksPointToLatestFullIntroOfThatDay() {
        for (LocalDate date : List.of(DEC_18, DEC_19, DEC_20, DEC_28)) {
            assertMailLink(date, A, new Link(DETAIL_LABEL, MailLinks.BASE_URL + "/repos/day/alpha?date=2026-12-18"));
        }
        for (LocalDate date : List.of(DEC_18, DEC_19)) {
            assertMailLink(date, B, new Link(REPO_LABEL, MailLinks.BASE_URL + "/repos/day/bravo"));
            assertMailLink(date, B_PLAIN, new Link(REPO_LABEL, MailLinks.BASE_URL + "/repos/day/plain"));
        }
        for (LocalDate date : List.of(DEC_18, DEC_19, DEC_28)) {
            assertMailLink(date, C, new Link(DETAIL_LABEL, MailLinks.BASE_URL + "/repos/day/charlie?date=2026-12-18"));
        }
    }

    @Test
    @DisplayName("F-048, F-041: 메일에 실린 레포 상세 주소를 모두 열면 200이고, 자세한 분석 보기로 연 화면에 그날 전체 소개 글이 있다")
    void everyMailLinkOpensThatDaysArticle() throws Exception {
        for (LocalDate date : PUBLIC_DAYS) {
            for (OutgoingMail mail : mails.get(date)) {
                List<Link> links = new ArrayList<>(htmlLinks(Jsoup.parse(mail.html())));
                links.addAll(textLinks(mail.text()));
                assertThat(links)
                        .as("%s %s 레포 상세 링크 (HTML + 텍스트, 링크 없는 레포는 12/18의 1개)", date, mail.subject())
                        .hasSize(date.equals(DEC_18) ? 18 : 20);
                for (Link link : links) {
                    assertOpens(link);
                }
            }
        }
    }

    /** 메일에서 뽑은 주소를 열어, 날짜가 있으면 그날 그 레포의 전체 소개 글이 모두 있는지 본다. */
    private void assertOpens(Link link) throws Exception {
        Page page = open(link.path());
        assertThat(page.status()).as(link.url()).isEqualTo(200);
        Matcher dated = DATED.matcher(link.path());
        if (link.label().equals(DETAIL_LABEL)) {
            assertThat(dated.matches()).as("날짜가 있는 주소 %s", link.url()).isTrue();
            assertShows(page, dated.group(1), LocalDate.parse(dated.group(2)));
        } else {
            assertThat(link.label()).as(link.url()).isEqualTo(REPO_LABEL);
            assertThat(link.path()).doesNotContain("?");
        }
    }

    // ── 계속 있는 레포의 제목 ──────────────────────────────────────

    @Test
    @DisplayName("DEC-50: 계속 있는 레포 줄의 제목은 최근 전체 소개의 hook, 없으면 레포 설명 한 문장이고, 둘 다 없으면 없다 (메일·W9)")
    void stayingLineTitle() throws Exception {
        assertStayTitle(DEC_19, A, List.of(Article.of(A, DEC_18).hook()));
        assertStayTitle(DEC_20, A, List.of(Article.of(A, DEC_18).hook()));
        assertStayTitle(DEC_19, C, List.of(Article.of(C, DEC_18).hook()));
        assertStayTitle(DEC_19, B, List.of(SUMMARY_B));
        assertStayTitle(DEC_19, B_PLAIN, List.of());
    }

    private void assertStayTitle(LocalDate date, String repo, List<String> title) throws Exception {
        for (OutgoingMail mail : mails.get(date)) {
            List<String> html = htmlEntry(mail, repo).select("p").eachText();
            assertThat(html.getFirst()).as("%s %s HTML 첫 줄", date, repo).contains(repo);
            assertThat(html.subList(1, html.size() - 1))
                    .as("%s %s %s HTML 제목", date, mail.subject(), repo)
                    .isEqualTo(title);
            List<String> text = textEntry(mail, repo).lines().map(String::strip).toList();
            assertThat(text.getFirst()).as("%s %s 텍스트 첫 줄", date, repo).contains(repo);
            assertThat(text.subList(1, text.size() - 1))
                    .as("%s %s %s 텍스트 제목", date, mail.subject(), repo)
                    .isEqualTo(title);
        }
        List<String> web = dayEntry(openDay(date), repo).select("p").eachText();
        assertThat(web.getLast()).as("%s %s W9 마지막 줄은 링크", date, repo).isIn(DETAIL_LABEL, REPO_LABEL);
        assertThat(web.subList(0, web.size() - 1)).as("%s %s W9 제목", date, repo).isEqualTo(title);
    }

    // ── W9 ─────────────────────────────────────────────────────

    @Test
    @DisplayName("F-012: W9에는 쉬운 설명과 왜 주목받나요가 있고 자세한 분석과 이전·다음 날 링크가 없으며, 레포마다 링크가 메일과 같다")
    void dayPageHasMailLinksWithoutDetail() throws Exception {
        for (LocalDate date : PUBLIC_DAYS) {
            Page page = openDay(date);
            List<String> repos = topOf(date);
            assertThat(page.doc().select("main li.rank-item"))
                    .as("%s W9 레포 수", date)
                    .hasSize(10);
            for (String repo : repos) {
                assertThat(htmlLinks(dayEntry(page, repo)))
                        .as("%s %s W9 링크 = 메일 링크", date, repo)
                        .isEqualTo(htmlLinks(htmlEntry(mails.get(date).getFirst(), repo)))
                        .allSatisfy(link -> assertThat(link.url()).doesNotContain("#"));
            }
            for (String repo : repos) {
                assertThat(page.html())
                        .as("%s %s W9에 자세한 분석 없음", date, repo)
                        .doesNotContain(ALL_DAYS.stream()
                                .map(d -> Article.of(repo, d).detail())
                                .toArray(String[]::new));
            }
            assertThat(page.doc().select("main a[href]").eachAttr("href").stream()
                            .filter(href -> href.matches(".*/archive/\\d{4}-.*")))
                    .as("%s W9 본문의 다른 날 링크", date)
                    .allMatch(href -> href.contains("/archive/" + date));
            assertThat(page.mainText()).doesNotContain("이전 날", "다음 날");
        }

        Article alpha = Article.of(A, DEC_18);
        assertThat(dayEntry(openDay(DEC_18), A).text())
                .as("12/18 W9의 A")
                .contains(alpha.hook(), alpha.easy(), "왜 주목받나요?", alpha.reason());
    }

    // ── W10의 날짜 ───────────────────────────────────────────────

    @Test
    @DisplayName("F-013, DEC-50: 앞선 날짜로 열면 소개 글만 그날 것이고, 나머지 칸은 날짜 없이 연 화면과 같다")
    void datedPageChangesOnlyTheArticle() throws Exception {
        publishFirstDayOfC();

        Page latest = open("/repos/" + C);
        Page dated = open("/repos/" + C + "?date=2026-12-08");

        assertShows(latest, C, DEC_18);
        assertShows(dated, C, DEC_8);
        assertThat(adminDescription(C).get("주요 기능")).contains("기본 기능 하나");
        assertThat(adminDescription(C).get("무엇")).contains("무엇을 하는지 적은 문단");
        assertThat(sectionText(latest, "저장소 정보")).contains("처음 소개");
        assertThat(adminVersions(C)).containsExactly(VersionRow.first("12/18"));
        assertThat(sectionText(latest, "비슷한 저장소")).contains(PEER);
        for (String title : List.of("저장소 정보", "비슷한 저장소", "깃줍 소개 기록")) {
            assertThat(sectionText(dated, title)).as(title).isEqualTo(sectionText(latest, title));
        }
    }

    @Test
    @DisplayName("F-013, DEC-50: 틀린 날짜, 소개가 없는 날, 계속 있던 날, 다시 돌아온 소개였던 날로 열면 200이고 가장 최근 전체 소개다")
    void unusableDateShowsLatestFullIntro() throws Exception {
        publishFirstDayOfC();

        assertShows(open("/repos/" + C + "?date=2026-12-08"), C, DEC_8);
        for (String date :
                List.of("abc", "2026-02-30", "", "2026-12-8", "2026-12-10", "2026-12-19", "2026-12-28", "2027-01-01")) {
            assertShows(open("/repos/" + C + "?date=" + date), C, DEC_18);
        }
        assertShows(open("/repos/" + A + "?date=2026-12-28"), A, DEC_18);
    }

    // ── 날 고르기 ────────────────────────────────────────────────

    @Test
    @DisplayName("F-013, DEC-50: 전체 소개가 2번인 레포에만 소개한 날 카드가 있고, 카드와 소개 기록의 날짜 링크가 그날 글을 연다")
    void pickingADayOpensThatDaysArticle() throws Exception {
        assertThat(introDays(open("/repos/" + C))).as("공개된 전체 소개가 1번일 때 C의 선택").isEmpty();
        publishFirstDayOfC();
        Map<String, LocalDate> fullDays = new LinkedHashMap<>();
        fullDays.put("2026년 12월 18일", DEC_18);
        fullDays.put("2026년 12월 8일", DEC_8);

        Page page = open("/repos/" + C);

        assertThat(page.status()).isEqualTo(200);
        assertDayRows(page, fullDays.keySet(), "2026년 12월 18일");
        Page earlier = openOtherDay(page);
        assertShows(earlier, C, DEC_8);
        assertDayRows(earlier, fullDays.keySet(), "2026년 12월 8일");
        Page back = openOtherDay(earlier);
        assertShows(back, C, DEC_18);
        assertDayRows(back, fullDays.keySet(), "2026년 12월 18일");

        List<Element> logDates = page.doc().select(".intro-log .intro-log__date");
        assertThat(logDates.stream().map(Element::text))
                .as("소개 기록 날짜")
                .containsExactly("2026년 12월 28일", "2026년 12월 18일", "2026년 12월 8일");
        assertThat(logDates.getFirst().hasAttr("href"))
                .as("다시 돌아온 소개였던 날은 링크가 아님")
                .isFalse();
        for (Element date : logDates.subList(1, 3)) {
            assertShows(open(date.attr("href")), C, fullDays.get(date.text()));
        }

        for (String repo : List.of(A, B)) {
            Page other = open("/repos/" + repo);
            assertThat(other.status()).as(repo).isEqualTo(200);
            assertThat(other.doc().select(".repo-head__name").text()).isEqualTo(repo);
            assertThat(introDays(other)).as("%s 날 선택", repo).isEmpty();
            assertThat(other.mainText()).doesNotContain("소개한 날 고르기", "다른 날 소개 보기");
        }
    }

    // ── 공개되지 않은 날 ──────────────────────────────────────────

    @Test
    @DisplayName("DEC-50: 발송 못 한 날에만 소개된 레포가 다음 날 계속 있는 레포로 실리면 메일과 W9에 링크가 없다")
    void hiddenRepoHasNoLink() throws Exception {
        for (OutgoingMail mail : mails.get(DEC_18)) {
            assertThat(htmlEntry(mail, HIDDEN).text()).contains(HIDDEN, "2일째");
            assertThat(htmlLinks(htmlEntry(mail, HIDDEN)))
                    .as("%s HTML", mail.subject())
                    .isEmpty();
            assertThat(textEntry(mail, HIDDEN)).contains(HIDDEN, "2일째");
            assertThat(textLinks(textEntry(mail, HIDDEN)))
                    .as("%s 텍스트", mail.subject())
                    .isEmpty();
        }
        Element entry = dayEntry(openDay(DEC_18), HIDDEN);
        assertThat(entry.text()).contains(HIDDEN, "2일째");
        assertThat(htmlLinks(entry)).as("W9").isEmpty();
    }

    @Test
    @DisplayName("F-013, F-048: 공개되지 않은 날의 글은 메일에도, 레포 상세·날짜별 상세·목록의 어떤 주소로도 나오지 않는다")
    void unpublishedArticleIsNeverShown() throws Exception {
        List<String> hidden = new ArrayList<>(Article.of(C, DEC_8).all());
        hidden.addAll(Article.of(HIDDEN, DEC_17).all());
        assertThat(jdbc.queryForList(
                        "select i.hook from introduction i join daily_run d on d.id = i.run_id where d.run_date in (?, ?)",
                        String.class,
                        DEC_8,
                        DEC_17))
                .as("글은 저장돼 있다")
                .contains(
                        Article.of(C, DEC_8).hook(), Article.of(HIDDEN, DEC_17).hook());

        for (String path : List.of(
                "/",
                "/archive",
                "/archive/dates",
                "/archive/2026-12-18",
                "/archive/2026-12-19",
                "/archive/2026-12-28",
                "/repos/" + C,
                "/repos/" + C + "?date=2026-12-08",
                "/repos/" + C + "?date=2026-12-18",
                "/repos/" + C + "?date=2026-12-19")) {
            Page page = open(path);
            assertThat(page.status()).as(path).isEqualTo(200);
            assertThat(page.html()).as(path).doesNotContain(hidden.toArray(String[]::new));
        }
        assertShows(open("/repos/" + C + "?date=2026-12-08"), C, DEC_18);
        for (String path : List.of(
                "/archive/2026-12-08",
                "/archive/2026-12-17",
                "/repos/" + HIDDEN,
                "/repos/" + HIDDEN + "?date=2026-12-17",
                "/repos/" + HIDDEN + "?date=2026-12-18")) {
            Page page = open(path);
            assertThat(page.status()).as(path).isEqualTo(404);
            assertThat(page.html()).as(path).doesNotContain(hidden.toArray(String[]::new));
        }
        assertThat(mails.values().stream().flatMap(List::stream))
                .hasSize(8)
                .allSatisfy(
                        mail -> assertThat(mail.html() + mail.text()).doesNotContain(hidden.toArray(String[]::new)));
    }

    // ── 이미 보낸 주소 ────────────────────────────────────────────

    @Test
    @DisplayName("F-048: 이미 보낸 주소 /archive/{날짜}#{앵커}와 /repos/{owner}/{name}은 계속 열리고 날짜별 상세에 앵커가 있다")
    void oldAddressesStillOpen() throws Exception {
        Page day18 = open("/archive/2026-12-18");
        assertThat(day18.status()).isEqualTo(200);
        for (String anchor : List.of("day--alpha", "day--bravo", "day--charlie", "day--hidden")) {
            Element entry = day18.doc().getElementById(anchor);
            assertThat(entry).as("/archive/2026-12-18#%s", anchor).isNotNull();
            assertThat(entry.text()).contains(anchor.replace("--", "/"));
        }
        assertThat(open("/archive/2026-12-20").doc().getElementById("day--alpha"))
                .as("/archive/2026-12-20#day--alpha")
                .isNotNull();

        assertShows(open("/repos/day/alpha"), A, DEC_18);
        Page bravo = open("/repos/day/bravo");
        assertThat(bravo.status()).isEqualTo(200);
        assertThat(bravo.doc().select("main h1").text()).isEqualTo(SUMMARY_B);
    }

    // ── 준비 ───────────────────────────────────────────────────

    /** 그날 탑10: {@code repos}가 1위부터, 나머지는 그날에만 있는 레포. 탑10마다 그날 글과 그 전날 나온 릴리스를 정한다. */
    private void prepare(LocalDate date, String... repos) {
        List<String> top = new ArrayList<>(List.of(repos));
        top.addAll(names("fill" + date.getDayOfMonth(), "f" + date.getDayOfMonth() + "x", 10 - repos.length));
        days.prepare(list(top));
        for (String repo : top) {
            github.givenRepo(
                    repo,
                    RepoResponse.of(repo)
                            .withReleases(List.of(new GitHubRelease(
                                    tag(date),
                                    tag(date),
                                    "바뀐 점",
                                    "https://github.com/" + repo + "/releases/tag/" + tag(date),
                                    date.minusDays(1)
                                            .atTime(12, 0)
                                            .atZone(CoreConfiguration.ZONE)
                                            .toInstant(),
                                    false,
                                    false))));
            llm.forPrompt(
                    promptKey(repo), Behavior.success(Article.of(repo, date).json()));
        }
    }

    private static String tag(LocalDate date) {
        return "v" + date.getMonthValue() + "." + date.getDayOfMonth();
    }

    /** 메일 준비까지 끝났지만 발송 창을 놓쳐 공개되지 않은 날. {@code repo}가 1위 전체 소개다. */
    private void missedDay(LocalDate date, String repo) {
        prepare(date, repo);
        clock.set(date, LocalTime.of(5, 0));
        runner.tick();
        assertThat(days.status(date)).as("%s 메일 준비 끝", date).isEqualTo("READY");
        clock.set(date, LocalTime.of(23, 0));
        runner.tick();
        assertThat(days.status(date)).as("%s 발송 놓침", date).isEqualTo("SEND_MISSED");
        assertIntro(date, repo, "FIRST", "FULL");
    }

    /** {@link #prepare}한 날을 돌려 발송하고, 그날 구독한 사람의 환영 메일까지 받는다. */
    private void publish(LocalDate date) throws Exception {
        days.run(date);
        mails.put(date, List.of(days.mailOn(date), welcomeMail("reader-" + date + "@example.com")));
    }

    private OutgoingMail welcomeMail(String email) throws Exception {
        mvc.perform(post("/subscribe").param("email", email).param("consent", "true"))
                .andReturn();
        List<SentMail> verify = mailSender.sentTo(email);
        assertThat(verify).as("%s 인증 메일", email).hasSize(1);
        Matcher token = MailLinks.VERIFY_URL.matcher(verify.getFirst().mail().text());
        assertThat(token.find()).as("인증 메일의 인증 주소").isTrue();
        mvc.perform(post("/subscribe/verify").param("token", token.group(1))).andReturn();
        List<OutgoingMail> welcome = mailSender.sentTo(email).stream()
                .map(SentMail::mail)
                .filter(m -> m.subject().equals("[깃줍] 구독을 환영해요"))
                .toList();
        assertThat(welcome).as("%s 환영 메일 (운영자 %s 아님)", email, OPERATOR).hasSize(1);
        return welcome.getFirst();
    }

    /** 12/18 발송 뒤 레포 설명 작업. {@link #B}·{@link #C}·{@link #PEER}에만 설명이 생긴다. */
    private void describe() {
        llm.reset();
        givenDescription(B, Description.of(SUMMARY_B, DescriptionCategory.OTHER));
        givenDescription(C, Description.of("찰리를 한 문장으로 적은 설명이에요.", DescriptionCategory.DEV_TOOLS));
        givenDescription(PEER, Description.of("피어를 한 문장으로 적은 설명이에요.", DescriptionCategory.DEV_TOOLS));
        for (String repo : List.of(C, PEER)) {
            repoInfo.givenRepo(repo, FakeRepoInfoClient.Response.of(repo).withTopics(List.of("cli")));
        }
        clock.set(DEC_18, LocalTime.of(8, 30));
        assertThat(describeJob(DEC_18).run().orElseThrow().created()).isEqualTo(3);
    }

    /** 12/8을 공개된 날로 바꾼다. C의 공개된 전체 소개가 12/8과 12/18, 2번이 된다. */
    private void publishFirstDayOfC() {
        assertThat(jdbc.update(
                        "update daily_run set status = 'SENT' where run_date = ? and status = 'SEND_MISSED'", DEC_8))
                .isEqualTo(1);
    }

    private void assertIntro(LocalDate date, String repo, String kind, String volume) {
        assertThat(days.introduction(date, repo))
                .as("%s %s", date, repo)
                .containsEntry("entry_kind", kind)
                .containsEntry("volume", volume);
    }

    private List<String> topOf(LocalDate date) {
        List<String> repos = jdbc.queryForList("""
                select r.full_name from introduction i
                join daily_run d on d.id = i.run_id join repository r on r.id = i.repo_id
                where d.run_date = ? order by i.rank
                """, String.class, date);
        assertThat(repos).as("%s 소개 행", date).hasSize(10);
        return repos;
    }

    // ── 메일 읽기 ───────────────────────────────────────────────

    private void assertMailLink(LocalDate date, String repo, Link expected) {
        for (OutgoingMail mail : mails.get(date)) {
            assertThat(htmlLinks(htmlEntry(mail, repo)))
                    .as("%s %s %s HTML", date, mail.subject(), repo)
                    .containsExactly(expected);
            assertThat(textLinks(textEntry(mail, repo)))
                    .as("%s %s %s 텍스트", date, mail.subject(), repo)
                    .containsExactly(expected);
        }
    }

    /** 메일 HTML에서 그 레포 하나의 칸. */
    private static Element htmlEntry(OutgoingMail mail, String repo) {
        List<Element> names = Jsoup.parse(mail.html()).select("a[href=https://github.com/" + repo + "]");
        assertThat(names).as("%s HTML의 %s", mail.subject(), repo).hasSize(1);
        Element entry = names.getFirst().closest("td");
        assertThat(entry).isNotNull();
        assertThat(entry.select("a[href^=https://github.com/]"))
                .as("%s 칸에는 레포가 하나", repo)
                .hasSize(1);
        return entry;
    }

    /** 메일 텍스트에서 그 레포 하나의 덩어리(빈 줄이나 다음 순위 줄 앞에서 나뉨). */
    private static String textEntry(OutgoingMail mail, String repo) {
        List<String> blocks = Arrays.stream(mail.text().split("\\n\\s*\\n|\\n(?=\\d+위 )"))
                .filter(block -> Arrays.asList(block.split("\\s+")).contains(repo))
                .toList();
        assertThat(blocks).as("%s 텍스트의 %s", mail.subject(), repo).hasSize(1);
        return blocks.getFirst().strip();
    }

    private static List<Link> htmlLinks(Element element) {
        return element.select("a[href^=" + MailLinks.BASE_URL + "/repos/]").stream()
                .map(a -> new Link(a.text(), a.attr("href")))
                .toList();
    }

    private static List<Link> textLinks(String text) {
        return TEXT_LINK
                .matcher(text)
                .results()
                .map(m -> new Link(m.group(1), m.group(2)))
                .toList();
    }

    // ── 화면 읽기 ───────────────────────────────────────────────

    private Page openDay(LocalDate date) throws Exception {
        Page page = open("/archive/" + date);
        assertThat(page.status()).as("W9 %s", date).isEqualTo(200);
        return page;
    }

    private static Element dayEntry(Page page, String repo) {
        Element entry = page.doc().getElementById(repo.replace("/", "--"));
        assertThat(entry).as("W9의 %s", repo).isNotNull();
        return entry;
    }

    private static List<Element> introDays(Page page) {
        assertThat(page.status()).isEqualTo(200);
        return page.doc().select(".intro-days__row");
    }

    /** 카드의 날짜 줄이 {@code labels} 순서이고, {@code current} 줄 하나만 보는 중이며 링크가 아니다. */
    private static void assertDayRows(Page page, Collection<String> labels, String current) {
        List<Element> rows = introDays(page);
        assertThat(rows.stream().map(r -> r.select(".intro-days__date").text()))
                .as("소개한 날, 최신순")
                .containsExactlyElementsOf(labels);
        assertThat(rows.stream()
                        .filter(r -> r.attr("aria-current").equals("true"))
                        .map(Element::text))
                .as("보고 있는 날")
                .containsExactly(current + " 보는 중");
        assertThat(rows.stream().filter(r -> !r.hasAttr("href")).map(Element::text))
                .as("링크가 아닌 줄")
                .containsExactly(current + " 보는 중");
    }

    /** 보고 있지 않은 하나뿐인 날의 링크를 연다. */
    private Page openOtherDay(Page page) throws Exception {
        List<Element> links =
                introDays(page).stream().filter(r -> r.hasAttr("href")).toList();
        assertThat(links).hasSize(1);
        return open(links.getFirst().attr("href"));
    }

    /** 제목이 {@code title}인 구역의 글. 구역이 없으면 실패한다. */
    private static String sectionText(Page page, String title) {
        List<Element> headings = page.doc().select("main h2").stream()
                .filter(h -> h.text().equals(title))
                .toList();
        assertThat(headings).as("W10 구역 %s", title).hasSize(1);
        Element section = headings.getFirst().closest("section");
        assertThat(section).isNotNull();
        return section.text();
    }

    /**
     * W10이 200이고 큰 제목·쉬운 설명·왜 주목받나요·자세한 분석이 모두 {@code date} 글이며 다른 날 글이 없다. 소개 기록에는 모든 날의 한 줄이
     * 있으므로 빼고 본다.
     */
    private static void assertShows(Page page, String repo, LocalDate date) {
        assertThat(page.status()).as("W10 %s %s", repo, date).isEqualTo(200);
        assertThat(page.doc().select("main .repo-head__name").text()).isEqualTo(repo);
        Article expected = Article.of(repo, date);
        assertThat(page.doc().select("main h1").text()).as("W10 큰 제목").isEqualTo(expected.hook());
        Element main = page.doc().select("main").first();
        assertThat(main).isNotNull();
        Element withoutLog = main.clone();
        withoutLog.select(".intro-log").remove();
        assertThat(withoutLog.text())
                .as("W10 %s %s 글", repo, date)
                .contains(expected.all())
                .contains(date.getMonthValue() + "월 " + date.getDayOfMonth() + "일에 쓴 글이에요.")
                .doesNotContain(ALL_DAYS.stream()
                        .filter(other -> !other.equals(date))
                        .flatMap(other -> Article.of(repo, other).all().stream())
                        .toArray(String[]::new));
    }
}
