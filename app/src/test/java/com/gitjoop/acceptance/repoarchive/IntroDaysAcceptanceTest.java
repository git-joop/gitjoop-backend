package com.gitjoop.acceptance.repoarchive;

import static org.assertj.core.api.Assertions.assertThat;

import com.gitjoop.acceptance.support.FakeRepoInfoClient;
import com.gitjoop.core.describe.DescriptionCategory;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import org.jsoup.nodes.Element;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * TE-037: 레포 상세(W10)의 "소개한 날" 카드 (F-013, DEC-50). 전체 소개가 5·6·7번인 레포에서 {@code 더 보기}의 경계와 접힘, 카드로 가는 링크,
 * 날을 바꿔도 그대로인 구역을 본다. 전체 소개가 2번인 레포의 날 고르기와 메일에서 오는 링크는 {@link RepoDayLinkAcceptanceTest}가 본다.
 *
 * <p>큰 제목과 소개 글에는 그날 날짜가 들어 있어({@link #fullIntro}) 다른 날 글이 나오면 실패한다. 소개 행은 최근 날부터 저장해, 저장한 순서로
 * 늘어놓아도 실패한다. 없음을 보는 테스트는 그 화면이 그려졌는지({@link #assertShows})를 먼저 본다.
 */
class IntroDaysAcceptanceTest extends RepoArchiveAcceptanceSupport {

    private static final String REPO = "days/many";
    private static final String PEER = "days/peer";

    /** 전체 소개를 한 날, 최신순. {@code n}번인 레포는 앞의 {@code n}개를 쓴다. */
    private static final List<LocalDate> DAYS = List.of(
            LocalDate.of(2026, 12, 18),
            LocalDate.of(2026, 12, 8),
            LocalDate.of(2026, 11, 27),
            LocalDate.of(2026, 11, 14),
            LocalDate.of(2026, 10, 30),
            LocalDate.of(2026, 10, 9),
            LocalDate.of(2025, 12, 21));

    private static final LocalDate LATEST = DAYS.get(0);
    private static final LocalDate FIFTH = DAYS.get(4);
    private static final LocalDate SIXTH = DAYS.get(5);

    private static final String DATE_TEXT = "(?s).*(\\d{4}-\\d{1,2}-\\d{1,2}|\\d{4}년|\\d+월|\\d+일|\\d+/\\d+).*";

    // ── 더 보기의 경계 ────────────────────────────────────────────

    @Test
    @DisplayName("F-013: 전체 소개가 5번이면 날짜 5개가 최신순으로 모두 보이고 더 보기가 없다")
    void fiveDaysAreAllVisible() throws Exception {
        publishFullIntros(5);

        Page page = openLatest();

        assertThat(dates(visibleRows(page))).containsExactlyElementsOf(labels(DAYS.subList(0, 5)));
        assertThat(card(page).select("details, summary")).isEmpty();
        assertThat(page.mainText()).doesNotContain("더 보기");
    }

    @Test
    @DisplayName("F-013: 전체 소개가 6번이면 최근 5개는 밖에, 가장 오래된 1개는 접힌 더 보기 안에 있다")
    void sixthDayIsFolded() throws Exception {
        publishFullIntros(6);

        Page page = openLatest();

        assertThat(dates(visibleRows(page))).containsExactlyElementsOf(labels(DAYS.subList(0, 5)));
        assertThat(dates(foldedRows(page))).containsExactly(label(SIXTH));
        assertFolded(page);
    }

    @Test
    @DisplayName("F-013: 7번인 레포의 더 보기는 날짜 없이 열거나 다섯째 날로 열면 접혀 있고, 여섯째 날로 열면 펼쳐져 있다")
    void moreIsOpenOnlyWhenCurrentDayIsInside() throws Exception {
        publishFullIntros(7);

        Page latest = openLatest();
        assertSplitOfSeven(latest);
        assertFolded(latest);
        assertCurrent(latest, LATEST);
        assertThat(currentRow(latest).closest("details")).isNull();

        Page sixth = open(address(SIXTH));
        assertShows(sixth, SIXTH);
        assertSplitOfSeven(sixth);
        assertThat(more(sixth).hasAttr("open")).as("여섯째 날의 더 보기가 펼쳐짐").isTrue();
        assertCurrent(sixth, SIXTH);
        assertThat(currentRow(sixth).closest("details")).isSameAs(more(sixth));

        Page fifth = open(address(FIFTH));
        assertShows(fifth, FIFTH);
        assertSplitOfSeven(fifth);
        assertFolded(fifth);
        assertCurrent(fifth, FIFTH);
        assertThat(currentRow(fifth).closest("details")).isNull();
    }

    // ── 날 고르기 ────────────────────────────────────────────────

    @Test
    @DisplayName("F-013, DEC-50: 7번인 레포의 다른 날 링크 6개를 열면 큰 제목과 소개 글이 그날 것이고 보는 중이 그날 하나에만 있다")
    void everyOtherDayLinkOpensThatDay() throws Exception {
        publishFullIntros(7);
        Map<String, LocalDate> dayOf = new LinkedHashMap<>();
        DAYS.subList(1, 7).forEach(day -> dayOf.put(label(day), day));

        List<Element> links = card(openLatest()).select("a");

        assertThat(dates(links)).as("접힌 쪽까지 다른 날 링크").containsExactlyElementsOf(dayOf.keySet());
        for (Element link : links) {
            LocalDate day = dayOf.get(date(link));
            Page page = open(link.attr("href"));
            assertShows(page, day);
            assertSplitOfSeven(page);
            assertCurrent(page, day);
        }
    }

    @Test
    @DisplayName("F-013, DEC-50: 날을 바꿔도 레포 정보, 깃줍 소개 기록, 비슷한 레포는 글자까지 같다")
    void otherSectionsStayTheSame() throws Exception {
        publishFullIntros(7, PEER);
        describe();

        Page latest = openLatest();

        Map<String, String> expected = unchangingSections(latest);
        assertThat(expected.get("저장소 정보")).contains("처음 소개 2025년 12월 21일");
        assertThat(adminVersions(REPO)).as("레포 설명이 있는 레포").containsExactly(VersionRow.first("12/18"));
        assertThat(expected.get("깃줍 소개 기록"))
                .containsSubsequence(DAYS.stream()
                        .flatMap(day -> Stream.of(label(day), REPO + " 주목받는 이유 " + day))
                        .toList());
        assertThat(expected.get("비슷한 저장소")).contains(PEER);
        for (LocalDate day : DAYS.subList(1, 7)) {
            Page page = open(address(day));
            assertShows(page, day);
            assertThat(unchangingSections(page)).as("%s로 연 화면", day).isEqualTo(expected);
        }
    }

    @Test
    @DisplayName("F-013: 틀린 날짜로 열면 200이고 보는 중이 가장 최근 전체 소개 날이며 더 보기는 접혀 있다")
    void wrongDateMarksLatestDay() throws Exception {
        publishFullIntros(7);

        for (String date : List.of("abc", "", "2026-02-30", "2026-10-9", "2026-10-10", "2027-01-01")) {
            Page page = open("/repos/" + REPO + "?date=" + date);
            assertShows(page, LATEST);
            assertSplitOfSeven(page);
            assertCurrent(page, LATEST);
            assertFolded(page);
        }
    }

    // ── 카드로 가는 링크와 소개 글 앞 ─────────────────────────────────

    @Test
    @DisplayName("F-013: 다른 날 소개 보기가 가리키는 id는 화면에 하나이고 소개한 날 카드다")
    void otherDaysLinkPointsToTheCard() throws Exception {
        publishFullIntros(7, PEER);
        describe();
        assertThat(adminVersions(REPO)).as("레포 설명이 있는 레포").containsExactly(VersionRow.first("12/18"));

        for (LocalDate day : List.of(LATEST, SIXTH)) {
            Page page = open(address(day));
            assertShows(page, day);
            assertThat(page.sectionTitles()).as("모든 구역이 그려진 화면").contains("깃줍 소개 기록", "저장소 정보", "비슷한 저장소");
            List<Element> links = otherDaysLinks(page);
            assertThat(links).hasSize(1);
            String href = links.getFirst().attr("href");
            assertThat(href).startsWith("#").hasSizeGreaterThan(1);
            List<Element> targets = page.doc().getElementsByAttributeValue("id", href.substring(1));
            assertThat(targets).as("id %s", href).hasSize(1);
            assertThat(targets.getFirst()).isSameAs(card(page));
        }
    }

    @Test
    @DisplayName("F-013: 전체 소개가 1번인 레포에는 소개한 날 카드와 다른 날 소개 보기가 없다")
    void singleIntroHasNoCard() throws Exception {
        publishFullIntros(1);

        Page page = openLatest();

        assertThat(page.sectionTitles()).contains("저장소 정보", "깃줍 소개 기록").doesNotContain("소개한 날");
        assertThat(otherDaysLinks(page)).isEmpty();
        assertThat(page.doc().select("main [id], main details, main a[href^=#]"))
                .isEmpty();
        assertThat(page.mainText()).doesNotContain("다른 날 소개 보기", "보는 중", "더 보기");
    }

    @Test
    @DisplayName("F-013, DEC-50: 소개 글 앞에는 날짜 글자도 날짜 선택도 없다")
    void nothingAboutDatesBeforeTheArticle() throws Exception {
        publishFullIntros(7);

        for (LocalDate day : List.of(LATEST, SIXTH)) {
            Page page = open(address(day));
            assertShows(page, day);
            assertThat(article(page).text()).as("소개 글의 첫 글자").startsWith("쉽게 설명하면 " + REPO + " 쉬운 설명 " + day);

            Element before = beforeArticle(page);

            assertThat(before.select("h1").text()).isEqualTo(hook(day));
            assertThat(before.text()).contains(REPO, "GitHub에서 보기");
            before.select("h1").remove();
            assertThat(before.text()).doesNotMatch(DATE_TEXT).doesNotContain("소개한 날", "다른 날", "보는 중");
            assertThat(before.select("select, input, form, details, time, a[href*=date=], a[href^=#]"))
                    .isEmpty();
        }
    }

    // ── 준비 ───────────────────────────────────────────────────

    /** {@link #REPO}의 공개된 전체 소개를 {@link #DAYS}의 앞 {@code count}일에 만든다. {@code others}는 가장 최근 날에만 함께 실린다. */
    private void publishFullIntros(int count, String... others) {
        publishDay(LATEST, Stream.concat(Stream.of(REPO), Stream.of(others)).toArray(String[]::new));
        DAYS.subList(1, count).forEach(day -> publishDay(day, REPO));
    }

    /** {@link #REPO}와 {@link #PEER}에 분류가 같은 레포 설명을 만든다. */
    private void describe() {
        for (String repo : List.of(REPO, PEER)) {
            givenDescription(repo, Description.of(repo + " 설명", DescriptionCategory.DEV_TOOLS));
            repoInfo.givenRepo(repo, FakeRepoInfoClient.Response.of(repo).withTopics(List.of("cli")));
        }
        clock.set(LATEST, LocalTime.of(8, 30));
        assertThat(describeJob(LATEST).run().orElseThrow().created()).isEqualTo(2);
    }

    // ── 화면 읽기 ───────────────────────────────────────────────

    /** 날짜 없는 주소로 열어 가장 최근 글이 그려졌는지 본다. */
    private Page openLatest() throws Exception {
        Page page = open("/repos/" + REPO);
        assertShows(page, LATEST);
        return page;
    }

    private static String address(LocalDate day) {
        return "/repos/" + REPO + "?date=" + day;
    }

    private static String hook(LocalDate day) {
        return REPO + " hook " + day;
    }

    private static List<String> articleTexts(LocalDate day) {
        return List.of(REPO + " 쉬운 설명 " + day, REPO + " 주목받는 이유 " + day, REPO + " 자세한 분석 " + day);
    }

    private static String label(LocalDate day) {
        return day.getYear() + "년 " + day.getMonthValue() + "월 " + day.getDayOfMonth() + "일";
    }

    private static List<String> labels(List<LocalDate> days) {
        return days.stream().map(IntroDaysAcceptanceTest::label).toList();
    }

    /** 200이고 큰 제목과 소개 글이 {@code day} 것이며 다른 날 글이 없다. */
    private static void assertShows(Page page, LocalDate day) {
        assertThat(page.status()).as("%s 화면", day).isEqualTo(200);
        assertThat(page.doc().select("main h1").eachText()).as("큰 제목").containsExactly(hook(day));
        assertThat(article(page).text())
                .as("%s 소개 글", day)
                .contains(articleTexts(day))
                .contains(day.getMonthValue() + "월 " + day.getDayOfMonth() + "일에 쓴 글이에요.")
                .doesNotContain(DAYS.stream()
                        .filter(other -> !other.equals(day))
                        .flatMap(other -> Stream.concat(Stream.of(hook(other)), articleTexts(other).stream()))
                        .toArray(String[]::new));
    }

    private static Element article(Page page) {
        return only(page.doc().select("main section[aria-label=소개 글]"), "소개 글");
    }

    /** {@code <main>}에서 소개 글과 그 뒤를 뺀 것. */
    private static Element beforeArticle(Page page) {
        Element main = only(page.doc().select("main"), "main").clone();
        Element article = only(main.select("section[aria-label=소개 글]"), "소개 글");
        for (Element at = article; !at.equals(main); at = at.parent()) {
            at.nextElementSiblings().remove();
        }
        article.remove();
        return main;
    }

    /** 제목이 {@code title}인 구역. */
    private static Element section(Page page, String title) {
        List<Element> headings = page.doc().select("main h2").stream()
                .filter(h -> h.text().equals(title))
                .toList();
        Element section = only(headings, title).closest("section");
        assertThat(section).as("%s 구역", title).isNotNull();
        return section;
    }

    private static Map<String, String> unchangingSections(Page page) {
        Map<String, String> texts = new LinkedHashMap<>();
        for (String title : List.of("저장소 정보", "깃줍 소개 기록", "비슷한 저장소")) {
            texts.put(title, section(page, title).text());
        }
        return texts;
    }

    private static Element card(Page page) {
        return section(page, "소개한 날");
    }

    private static Element more(Page page) {
        Element more = only(card(page).select("details"), "더 보기");
        assertThat(only(more.select("> summary"), "더 보기 글자").text()).endsWith("더 보기");
        return more;
    }

    private static List<Element> visibleRows(Page page) {
        return card(page).select("li").stream()
                .filter(row -> row.closest("details") == null)
                .toList();
    }

    private static List<Element> foldedRows(Page page) {
        return more(page).select("li");
    }

    private static String date(Element row) {
        return row.select(".intro-days__date").text();
    }

    private static List<String> dates(List<Element> rows) {
        return rows.stream().map(IntroDaysAcceptanceTest::date).toList();
    }

    private static List<Element> otherDaysLinks(Page page) {
        return page.doc().select("main a").stream()
                .filter(a -> a.text().equals("다른 날 소개 보기"))
                .toList();
    }

    /** {@code 보는 중} 글자가 있는 하나뿐인 줄. */
    private static Element currentRow(Page page) {
        Element row = only(page.doc().select("main :containsOwn(보는 중)"), "보는 중").closest("li");
        assertThat(row).as("보는 중이 있는 줄").isNotNull();
        return row;
    }

    private static void assertSplitOfSeven(Page page) {
        assertThat(dates(visibleRows(page))).as("늘 보이는 날").containsExactlyElementsOf(labels(DAYS.subList(0, 5)));
        assertThat(dates(foldedRows(page))).as("더 보기 안의 날").containsExactlyElementsOf(labels(DAYS.subList(5, 7)));
    }

    private static void assertFolded(Page page) {
        assertThat(more(page).hasAttr("open")).as("더 보기가 펼쳐짐").isFalse();
    }

    /** {@code 보는 중}이 {@code day} 줄 하나에만 있고, 카드에서 그 줄만 링크가 아니다. */
    private static void assertCurrent(Page page, LocalDate day) {
        assertThat(date(currentRow(page))).as("보는 중인 날").isEqualTo(label(day));
        assertThat(dates(card(page).select("[aria-current=true]"))).containsExactly(label(day));
        assertThat(dates(card(page).select("li").stream()
                        .filter(row -> row.select("a[href]").isEmpty())
                        .toList()))
                .as("링크가 아닌 줄")
                .containsExactly(label(day));
    }

    private static Element only(List<Element> elements, String what) {
        assertThat(elements).as(what).hasSize(1);
        return elements.getFirst();
    }
}
