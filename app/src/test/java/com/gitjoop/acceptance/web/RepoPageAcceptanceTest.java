package com.gitjoop.acceptance.web;

import static org.assertj.core.api.Assertions.assertThat;

import com.gitjoop.acceptance.support.TestData.SnapshotRef;
import com.gitjoop.acceptance.support.TrendingFixtures;
import com.gitjoop.batch.collect.TrendingItem;
import com.gitjoop.core.run.DailyRunStatus;
import java.time.LocalDate;
import java.util.List;
import java.util.regex.Pattern;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * 레포 상세 인수 테스트 (TE-007, FE-018): F-013 깃줍 소개 기록(날짜, 순위, 전체/짧은 소개)·가장 최근 전체 소개·GitHub 링크, 없는 레포 404.
 */
class RepoPageAcceptanceTest extends WebAcceptanceSupport {

    private static final LocalDate DAY_1 = LocalDate.of(2026, 11, 20);
    private static final LocalDate DAY_2 = LocalDate.of(2026, 11, 22); // 미리보기로 보낸 날
    private static final LocalDate DAY_3 = LocalDate.of(2026, 11, 24);
    private static final LocalDate TODAY = LocalDate.of(2026, 11, 25); // 진행 중

    private static final String REPO = "acme/linter";
    private static final String ANCHOR = "acme--linter";
    private static final Pattern HISTORY_LINK =
            Pattern.compile("class=\"intro-log__day\" href=\"(/archive/[0-9-]+#acme--linter)\"");

    /**
     * acme/linter: DAY_1 7위 전체 소개 → DAY_2(미리보기) 3위 짧은 소개 → DAY_3 2위 전체 소개 → 오늘(진행 중) 1위 전체 소개.
     */
    private void prepareHistory() {
        day(DAY_1, false, 7, true);
        day(DAY_2, true, 3, false);
        day(DAY_3, false, 2, true);
        SnapshotRef today = data.successfulSnapshot(TODAY, DailyRunStatus.ANALYZING, items(1));
        fullIntro(today.runId(), REPO, 1, TODAY);
    }

    private void day(LocalDate date, boolean preview, int rank, boolean full) {
        SnapshotRef ref = data.successfulSnapshot(date, DailyRunStatus.SENT, items(rank));
        jdbc.update("update daily_run set preview = ? where id = ?", preview, ref.runId());
        if (full) {
            fullIntro(ref.runId(), REPO, rank, date);
        } else {
            shortIntro(ref.runId(), REPO, rank);
        }
    }

    /** Trending 25개 중 {@code rank}위를 acme/linter로 바꾼 목록. 총 스타는 날마다 다르다(순위에서 나옴). */
    private static List<TrendingItem> items(int rank) {
        return TrendingFixtures.normal().stream()
                .map(i -> i.rank() == rank ? TrendingFixtures.item(rank, REPO) : i)
                .toList();
    }

    // ── F-013 ───────────────────────────────────────────────────────

    @Test
    void F013_소개_이력이_날짜_순위_소개_분량과_함께_최신순으로_보인다() throws Exception {
        prepareHistory();

        Page page = open("/repos/" + REPO);

        assertThat(page.status()).isEqualTo(200);
        assertThat(page.view()).isEqualTo("pages/repo");
        // 공개된 날(미리보기 포함)만, 최신순. 날짜는 그날 W9의 이 레포 위치로 간다.
        assertThat(page.all(HISTORY_LINK))
                .containsExactly(
                        "/archive/2026-11-24#" + ANCHOR,
                        "/archive/2026-11-22#" + ANCHOR,
                        "/archive/2026-11-20#" + ANCHOR);
        String history = page.main().substring(page.main().indexOf("깃줍 소개 기록"));
        assertThat(history)
                .containsSubsequence(
                        "2026년 11월 24일",
                        "2위",
                        REPO + " 주목받는 이유 " + DAY_3,
                        "2026년 11월 22일",
                        "3위",
                        "짧은 소개만 보낸 날",
                        "2026년 11월 20일",
                        "7위",
                        REPO + " 주목받는 이유 " + DAY_1);
        assertThat(history).doesNotContain("11/25");
    }

    @Test
    void F013_가장_최근_공개된_전체_소개_내용이_보인다() throws Exception {
        prepareHistory();

        Page page = open("/repos/" + REPO);
        String main = page.main();

        assertThat(main).contains("쉽게 설명하면", REPO + " 쉬운 설명 " + DAY_3);
        // 왜 주목받나요·안내·자세한 분석은 가장 최근 전체 소개 구역에 있다(04 §7.7, 02 §6.7).
        String latest = main.substring(main.indexOf("aria-label=\"소개 글\""), main.indexOf("깃줍 소개 기록"));
        assertThat(latest)
                .doesNotContain(REPO + " hook " + DAY_3, REPO + " 한 줄 소개 " + DAY_3, "<details", "펼치기", "접기")
                .containsSubsequence(
                        "쉽게 설명하면",
                        REPO + " 쉬운 설명 " + DAY_3,
                        "왜 주목받나요?",
                        REPO + " 주목받는 이유 " + DAY_3,
                        "근거: README 업데이트, CHANGELOG 업데이트",
                        REPO + " 자세한 분석 " + DAY_3,
                        "11월 24일에 쓴 글이에요.",
                        "href=\"/archive/2026-11-24#" + ANCHOR + "\">그날 소개 보기</a>");
        assertThat(page.mainText()).doesNotContain("날짜별 소개에서", "생긴 지", "소개 횟수");
        assertThat(main.substring(main.indexOf("깃줍 소개 기록"))).contains(REPO + " 주목받는 이유 " + DAY_3);
        // 진행 중인 날의 소개는 보이지 않는다
        assertThat(page.html()).doesNotContain(REPO + " hook " + TODAY);
        // 연속 탑10 문구 없음 (planning/02 §4.2)
        assertThat(page.html()).doesNotContain("연속 탑10", "오늘 처음 탑10");
    }

    /** BE-119 (F-013, DEC-50): 주소의 날짜로 그날 글을 보고, 틀리거나 공개되지 않은 날짜면 오류 없이 가장 최근 글을 본다. */
    @Test
    void F013_주소의_날짜로_그날_소개_글이_보이고_검색_엔진에는_올리지_않는다() throws Exception {
        prepareHistory();

        Page latest = open("/repos/" + REPO);
        Page dated = open("/repos/" + REPO + "?date=" + DAY_1);

        assertThat(dated.status()).isEqualTo(200);
        assertThat(dated.mainText())
                .contains(
                        REPO + " hook " + DAY_1,
                        REPO + " 쉬운 설명 " + DAY_1,
                        REPO + " 자세한 분석 " + DAY_1,
                        "11월 20일에 쓴 글이에요.")
                .doesNotContain(REPO + " hook " + DAY_3, REPO + " 쉬운 설명 " + DAY_3, REPO + " 자세한 분석 " + DAY_3);
        assertThat(description(dated)).isEqualTo(description(latest)).isEqualTo(REPO + " 한 줄 소개 " + DAY_3);
        assertThat(noindex(dated)).isTrue();
        assertThat(noindex(latest)).isFalse();
    }

    /** FE-047 (F-013, DEC-50): 소개 기록과 소개한 날 카드의 주소를 열면 그날 글이다. 어느 주소로 열어도 접히지 않고 앵커가 없다(DEC-51). */
    @Test
    void F013_소개_기록과_소개한_날_카드의_링크로_그날_글이_접히지_않고_열린다() throws Exception {
        prepareHistory();

        Document latest = Jsoup.parse(open("/repos/" + REPO).html());
        assertNotFolded(latest);
        assertThat(latest.select(".intro-days__row").eachText()).containsExactly("2026년 11월 24일 보는 중", "2026년 11월 20일");
        assertThat(latest.select(".intro-days__row[aria-current=true]").eachText())
                .containsExactly("2026년 11월 24일 보는 중");
        assertThat(latest.select(".intro-log__date").eachText())
                .containsExactly("2026년 11월 24일", "2026년 11월 22일", "2026년 11월 20일");
        assertThat(latest.select(".intro-days a").eachAttr("href"))
                .containsExactly("/repos/" + REPO + "?date=" + DAY_1);
        assertThat(latest.select("a.intro-log__date").eachAttr("href"))
                .containsExactly("/repos/" + REPO + "?date=" + DAY_3, "/repos/" + REPO + "?date=" + DAY_1);

        Document dated = Jsoup.parse(open("/repos/" + REPO + "?date=" + DAY_1).html());
        assertNotFolded(dated);
        assertThat(dated.select("section.repo-intro > .detail-body > .detail-section > p")
                        .text())
                .isEqualTo(REPO + " 자세한 분석 " + DAY_1);
        assertThat(dated.select(".intro-days__row").eachText()).containsExactly("2026년 11월 24일", "2026년 11월 20일 보는 중");
        assertThat(dated.select(".intro-days__row[aria-current=true]").eachText())
                .containsExactly("2026년 11월 20일 보는 중");
        assertThat(dated.select(".intro-days a").eachAttr("href")).containsExactly("/repos/" + REPO + "?date=" + DAY_3);
    }

    /** 자세한 분석이 하나 있고, 소개한 날이 5개 이하라 접는 요소가 없으며, 소개 글에 앵커가 없다. */
    private static void assertNotFolded(Document page) {
        assertThat(page.select("section.repo-intro > .detail-body")).hasSize(1);
        assertThat(page.select("main details")).isEmpty();
        assertThat(page.select(".repo-body__about[id], .repo-body__about [id]")).isEmpty();
        assertThat(page.select("script")).isEmpty();
    }

    /** 버전 줄의 연도는 오늘이나 다른 날이 아니라 소개한 날과 견준다 (02 §6.3). */
    @Test
    void F041_버전_줄은_소개한_날과_해가_다른_릴리스만_연도까지_보인다() throws Exception {
        LocalDate introDay = LocalDate.of(2025, 12, 30);
        SnapshotRef ref = data.successfulSnapshot(introDay, DailyRunStatus.SENT, items(1));
        fullIntro(ref.runId(), REPO, 1, introDay);
        jdbc.update("update introduction set detail_doc = ? where run_id = ?", """
                {"version":2,"sections":[{"title":"최근에 바뀐 점","blocks":[
                  {"type":"release","version":"v2.0.0","date":"2025-12-23","items":["올해 바뀐 점"]},
                  {"type":"release","version":"v1.9.0","date":"2024-12-20","items":["지난해 바뀐 점"]}]}]}""", ref.runId());

        Document page = Jsoup.parse(open("/repos/" + REPO).html());

        assertThat(page.select(".detail-section > *").eachText())
                .containsExactly("최근에 바뀐 점", "v2.0.0 (12/23)", "올해 바뀐 점", "v1.9.0 (2024/12/20)", "지난해 바뀐 점");
    }

    @ParameterizedTest
    @ValueSource(strings = {"2026-11-25", "2026-11-22", "2026-11-21", "2026-1-5", "abc", "", "2026-02-30"})
    void F013_진행_중인_날_짧은_소개_날_틀린_날짜로_열면_가장_최근_글이다(String date) throws Exception {
        prepareHistory();

        Page page = open("/repos/" + REPO + "?date=" + date);

        assertThat(page.status()).isEqualTo(200);
        assertThat(page.main()).isEqualTo(open("/repos/" + REPO).main());
        assertThat(page.mainText()).contains(REPO + " hook " + DAY_3, "11월 24일에 쓴 글이에요.");
        assertThat(page.html()).doesNotContain(REPO + " hook " + TODAY, REPO + " 자세한 분석 " + TODAY);
        assertThat(noindex(page)).isTrue();
    }

    private static String description(Page page) {
        return Jsoup.parse(page.html()).select("meta[name=description]").attr("content");
    }

    private static boolean noindex(Page page) {
        return Jsoup.parse(page.html())
                .select("meta[name=robots]")
                .attr("content")
                .contains("noindex");
    }

    @Test
    void F013_GitHub_레포_링크가_있다() throws Exception {
        prepareHistory();

        Page page = open("/repos/" + REPO);

        assertThat(page.main()).contains("href=\"https://github.com/" + REPO + "\"", "GitHub에서 보기");
        assertThat(page.mainText()).contains(REPO + " " + REPO + " hook " + DAY_3);
    }

    @Test
    void F013_전체_소개를_받은_적이_없는_레포는_안내_문구와_이력만_보인다() throws Exception {
        day(DAY_2, true, 3, false);

        Page page = open("/repos/" + REPO);

        assertThat(page.status()).isEqualTo(200);
        assertThat(page.main()).contains("href=\"https://github.com/" + REPO + "\"");
        assertThat(page.main()).doesNotContain("아직 자세히 소개한 적이 없어요");
        assertThat(page.all(HISTORY_LINK)).containsExactly("/archive/2026-11-22#" + ANCHOR);
        assertThat(page.main()).containsSubsequence("2026년 11월 22일", "3위", "짧은 소개만 보낸 날");
        assertThat(page.main()).doesNotContain("aria-label=\"소개 글\"", "쉽게 설명하면");
    }

    @Test
    void F013_이름은_대소문자를_구분하지_않는다() throws Exception {
        prepareHistory();

        Page page = open("/repos/ACME/Linter");

        assertThat(page.status()).isEqualTo(200);
        assertThat(page.mainText()).contains(REPO + " " + REPO + " hook " + DAY_3);
    }

    // ── 404 ─────────────────────────────────────────────────────────

    @Test
    void 없는_레포와_공개된_소개가_없는_레포는_404다() throws Exception {
        prepareHistory();
        // Trending에만 있고 소개 행이 없는 레포 (DAY_1의 25위)
        // 진행 중인 날에만 소개된 레포
        SnapshotRef today = data.successfulSnapshot(
                LocalDate.of(2026, 11, 26), DailyRunStatus.READY, List.of(TrendingFixtures.item(1, "only/today")));
        fullIntro(today.runId(), "only/today", 1, LocalDate.of(2026, 11, 26));

        for (String path : List.of("/repos/nobody/nothing", "/repos/" + repoOf(25), "/repos/only/today")) {
            Page page = open(path);
            assertThat(page.status()).as(path).isEqualTo(404);
            assertThat(page.view()).isEqualTo("error/404");
            assertThat(page.main()).contains("주울 게 없는 곳이에요");
        }
    }
}
