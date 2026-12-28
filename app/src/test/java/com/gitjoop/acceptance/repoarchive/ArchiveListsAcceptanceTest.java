package com.gitjoop.acceptance.repoarchive;

import static com.gitjoop.acceptance.support.MultiDayRunner.hookOf;
import static com.gitjoop.acceptance.support.MultiDayRunner.list;
import static com.gitjoop.acceptance.support.MultiDayRunner.names;
import static com.gitjoop.acceptance.support.MultiDayRunner.oneLinerOf;
import static org.assertj.core.api.Assertions.assertThat;

import com.gitjoop.acceptance.support.FakeRepoInfoClient;
import com.gitjoop.acceptance.support.MultiDayRunner;
import com.gitjoop.batch.collect.TrendingItem;
import com.gitjoop.batch.schedule.DailyBatchRunner;
import com.gitjoop.core.describe.DescriptionCategory;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.assertj.core.api.SoftAssertions;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.jsoup.select.Elements;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * TE-028: 달이 바뀌는 나흘을 실제 하루 배치로 돌리고 레포 정보 갱신·레포 설명 작업까지 마친 DB로 날짜별 목록(W8)과 레포 아카이브(W13)를 본다
 * (F-011, F-046, F-047, DEC-33, DEC-44, 04-ui-design.md §7.5·§7.9).
 *
 * <p>칸마다 검색, 분류·언어 거르기, 페이지는 {@link RepoArchiveSearchAcceptanceTest}·{@link RepoArchiveListAcceptanceTest}가,
 * 공개되지 않은 날이 목록에 없는 것은 {@code web/ArchiveAcceptanceTest}가 본다.
 */
@DisplayName("달이 바뀌는 여러 날의 날짜별 목록과 레포 아카이브")
class ArchiveListsAcceptanceTest extends RepoArchiveAcceptanceSupport {

    private static final LocalDate NOV_29 = LocalDate.of(2026, 11, 29);
    private static final LocalDate NOV_30 = LocalDate.of(2026, 11, 30);
    private static final LocalDate DEC_1 = LocalDate.of(2026, 12, 1);
    private static final LocalDate DEC_2 = LocalDate.of(2026, 12, 2);

    private static final List<String> BASE = names("base", "k", 10);
    private static final String KEEPER = "photo/keeper";
    private static final String NINJA = "mark/ninja";
    private static final String BOX = "tool/box";
    private static final String SOLO = "plain/solo";

    private static final String EMPTY_TEXT = "아직 주운 저장소가 없어요. 첫 메일을 보내면 여기에 모아 둘게요.";

    @Autowired
    private DailyBatchRunner runner;

    private MultiDayRunner days;

    @BeforeEach
    void multiDayRunner() {
        days = new MultiDayRunner(clock, trending, github, llm, mailSender, runner, jdbc);
    }

    // ── 1. 달이 바뀌는 여러 날 ─────────────────────────────────────

    @Test
    @DisplayName("TE-028 기준1 (F-011): 날짜별 목록은 달마다 묶여 최신순이고, 가장 최근 날 하나만 강조되며, 새로 들어온 레포가 없는 날은 '새 레포 없음'이다")
    void dateListIsGroupedByMonthNewestFirst() throws Exception {
        publishFourDays();

        Document page = open("/archive/dates").doc();

        SoftAssertions soft = new SoftAssertions();
        soft.assertThat(page.select(".month__title").eachText()).as("달 제목").containsExactly("2026년 12월", "2026년 11월");
        soft.assertThat(page.select(".month").stream()
                        .map(month -> month.select(".day-row").stream()
                                .map(ArchiveListsAcceptanceTest::dayRow)
                                .toList())
                        .toList())
                .as("달마다 날짜 칸 | 날짜 | 새 레포 수 | 한 줄 소개")
                .containsExactly(
                        List.of(
                                "2 수 | 12월 2일 (수) | 새 저장소 3개 | " + hookOf(NINJA),
                                "1 화 | 12월 1일 (화) | 새 저장소 없음 | 오늘 탑10은 모두 계속 있던 저장소예요"),
                        List.of(
                                "30 월 | 11월 30일 (월) | 새 저장소 1개 | " + hookOf(KEEPER),
                                "29 일 | 11월 29일 (일) | 새 저장소 10개 | " + hookOf(BASE.getFirst())));
        soft.assertThat(page.select(".day-cell.seat--lead").eachText())
                .as("강조된 날짜 칸")
                .containsExactly("2 수");
        soft.assertAll();
    }

    @Test
    @DisplayName("TE-028 기준1 (F-011, F-012): 날짜별 목록의 날짜 링크를 누르면 그날 상세가 열리고 새로 들어온 레포 수가 목록과 같다")
    void dateLinkOpensThatDay() throws Exception {
        publishFourDays();

        Elements links = open("/archive/dates").doc().select(".day-row a.day-row__date");

        assertThat(links.eachAttr("href"))
                .containsExactly("/archive/" + DEC_2, "/archive/" + DEC_1, "/archive/" + NOV_30, "/archive/" + NOV_29);
        List<Integer> newRepos = new ArrayList<>();
        SoftAssertions soft = new SoftAssertions();
        for (Element link : links) {
            Page day = open(link.attr("href"));
            soft.assertThat(day.status()).as("%s 상태", link.attr("href")).isEqualTo(200);
            soft.assertThat(day.mainText()).as("%s 상세의 날짜", link.attr("href")).contains(link.text());
            newRepos.add(day.doc().select(".digest__new li.rank-item").size());
        }
        soft.assertThat(newRepos).as("날마다 상세의 새로 들어온 레포 수").containsExactly(3, 0, 1, 10);
        soft.assertAll();
    }

    @Test
    @DisplayName(
            "TE-028 기준1 (F-046): 레포 아카이브 줄의 별 수·언어·분류·마지막 소개는 저장된 값이고, 받은 레포 정보가 없으면 마지막 수집 값이며, 계속 있는 레포로 실린 날은 마지막 소개가 아니다")
    void archiveRowsShowStoredValues() throws Exception {
        publishFourDays();

        Page page = open("/archive");

        assertThat(page.rowNames()).as("소개한 레포 전부").hasSize(14);
        SoftAssertions soft = new SoftAssertions();
        soft.assertThat(stored(KEEPER)).as("%s 저장된 값", KEEPER).isEqualTo(storedRow(45_299, "Rust", "MEDIA"));
        soft.assertThat(meta(page, KEEPER))
                .as("%s: 12/2까지 계속 있었지만 마지막 소개는 11/30", KEEPER)
                .containsExactly("45.2k", "Rust", "사진·미디어", "마지막 소개 2026년 11월 30일");
        soft.assertThat(stored(NINJA)).as("%s 저장된 값", NINJA).isEqualTo(storedRow(71_999, "Rust", "DOCS"));
        soft.assertThat(meta(page, NINJA))
                .as("%s: 별 수는 수집 값(70,000)이 아니라 받은 레포 정보", NINJA)
                .containsExactly("71.9k", "Rust", "문서·글", "마지막 소개 2026년 12월 2일");
        soft.assertThat(stored(BOX)).as("%s 저장된 값", BOX).isEqualTo(storedRow(12_345, "Python", "DEV_TOOLS"));
        soft.assertThat(meta(page, BOX)).as(BOX).containsExactly("12.3k", "Python", "개발 도구", "마지막 소개 2026년 12월 2일");
        soft.assertThat(stored(SOLO)).as("%s 저장된 값", SOLO).isEqualTo(storedRow(null, null, "OTHER"));
        soft.assertThat(meta(page, SOLO))
                .as("%s: 받은 정보가 없고 언어도 없음", SOLO)
                .containsExactly("999", "기타", "마지막 소개 2026년 12월 2일");
        soft.assertThat(stored(BASE.get(1))).as("%s 저장된 값", BASE.get(1)).isEqualTo(storedRow(null, null, null));
        soft.assertThat(meta(page, BASE.get(1)))
                .as("%s: 레포 설명이 없어 분류가 없음", BASE.get(1))
                .containsExactly("9,800", "Java", "마지막 소개 2026년 11월 29일");
        soft.assertThat(page.row(KEEPER).select(".repo-row__summary").text())
                .as("%s 한 문장 설명", KEEPER)
                .isEqualTo("추억을 모아 두는 도구");
        soft.assertThat(page.row(BASE.get(1)).select(".repo-row__summary").text())
                .as("%s 한 문장 설명: 레포 설명이 없으면 소개의 한 줄 소개", BASE.get(1))
                .isEqualTo(oneLinerOf(BASE.get(1)));
        soft.assertAll();
    }

    @Test
    @DisplayName("TE-028 기준1 (F-046, DEC-44): 같은 언어의 언어 점 클래스는 레포 아카이브, 첫 화면, 레포 상세에서 같다")
    void languageDotIsTheSameOnThreeScreens() throws Exception {
        publishFourDays();

        Page archive = open("/archive");
        Elements home = open("/").doc().select(".home-more li");

        assertThat(home.select(".home-repo__name").eachText()).as("첫 화면 4~6위").startsWith(NINJA, BOX, SOLO);
        SoftAssertions soft = new SoftAssertions();
        for (Element item : home) {
            String repo = item.select(".home-repo__name").text();
            String expected = languageDot(item);
            soft.assertThat(expected).as("%s 첫 화면 언어와 점", repo).matches(repo.equals(SOLO) ? "" : "lang-dot .+");
            soft.assertThat(languageDot(archive.row(repo)))
                    .as("%s 레포 아카이브 언어와 점", repo)
                    .isEqualTo(expected);
            soft.assertThat(languageDot(open("/repos/" + repo).doc().selectFirst(".repo-head__meta")))
                    .as("%s 레포 상세 언어와 점", repo)
                    .isEqualTo(expected);
        }
        soft.assertThat(languageDot(archive.row(KEEPER)))
                .as("레포 아카이브의 두 Rust 레포")
                .isEqualTo(languageDot(archive.row(NINJA)));
        soft.assertThat(archive.row(BOX).select(".lang-dot").attr("class"))
                .as("Python 점은 Rust 점과 다르다")
                .isNotEqualTo(archive.row(NINJA).select(".lang-dot").attr("class"));
        soft.assertAll();
    }

    @Test
    @DisplayName("TE-028 기준1 (F-046, F-047): 최근 소개순·별 많은 순·이름순으로 정렬되고, 검색어와 분류·언어 거르기·정렬을 함께 쓸 수 있다")
    void sortSearchAndFilterWorkTogether() throws Exception {
        publishFourDays();

        SoftAssertions soft = new SoftAssertions();
        List<String> recent = new ArrayList<>(List.of(NINJA, SOLO, BOX, KEEPER));
        recent.addAll(BASE);
        soft.assertThat(open("/archive").rowNames()).as("최근 소개순(기본)").isEqualTo(recent);
        List<String> stars = new ArrayList<>(List.of(NINJA, KEEPER, BOX));
        stars.addAll(BASE);
        stars.add(SOLO);
        soft.assertThat(open("/archive?sort=stars").rowNames()).as("별 많은 순").isEqualTo(stars);
        List<String> byName = new ArrayList<>(BASE);
        byName.addAll(List.of(NINJA, KEEPER, SOLO, BOX));
        soft.assertThat(open("/archive?sort=name").rowNames()).as("이름순").isEqualTo(byName);

        soft.assertThat(open("/archive?lang=Rust&sort=name").rowNames())
                .as("언어 Rust, 이름순")
                .containsExactly(NINJA, KEEPER);
        soft.assertThat(open("/archive?q=백업").rowNames())
                .as("주요 기능에 '백업'이 든 레포")
                .containsExactly(BOX, KEEPER);
        soft.assertThat(open("/archive?q=백업&sort=stars").rowNames())
                .as("'백업', 별 많은 순")
                .containsExactly(KEEPER, BOX);
        Page filtered = open("/archive?q=백업&cat=media&lang=Rust");
        soft.assertThat(filtered.rowNames()).as("'백업' + 사진·미디어 + Rust").containsExactly(KEEPER);
        soft.assertThat(filtered.doc().select(".repo-row__hit").text())
                .as("걸린 곳 한 줄")
                .startsWith("저장소 설명 ")
                .contains("사진 자동 백업");
        soft.assertThat(Page.marks(filtered.doc().body())).as("강조된 글자").containsExactly("백업");
        soft.assertAll();
    }

    @Test
    @DisplayName("TE-028 기준1 (F-047, DEC-33): 없는 말을 찾으면 줄이 없고 빈손 줍더지와 안내가 있으며 구독 버튼은 없다")
    void noResultShowsEmptyHandedMole() throws Exception {
        publishFourDays();

        Page page = open("/archive?q=없는말xyz");

        assertThat(page.status()).isEqualTo(200);
        assertThat(page.rowNames()).isEmpty();
        assertThat(page.doc().select("main .empty-state")).hasSize(1);
        Element empty = page.doc().select("main .empty-state").getFirst();
        assertThat(empty.select("img").eachAttr("src")).containsExactly("/brand/svg/mole-12-empty.svg");
        assertThat(empty.text()).isEqualTo("맞는 저장소가 없어요 다른 말로 찾거나 분류를 ‘전체’로 바꿔 보세요.");
    }

    // ── 2. 공개된 날이 없는 처음 상태 ──────────────────────────────

    @Test
    @DisplayName("TE-028 기준2 (F-011, F-046, DEC-33): 공개된 날이 없으면 두 목록 모두 졸린 줍더지, 안내 문장, 구독 버튼이 있다")
    void bothListsAreEmptyBeforeTheFirstMail() throws Exception {
        days.collectFails(NOV_29);

        SoftAssertions soft = new SoftAssertions();
        for (String path : List.of("/archive/dates", "/archive")) {
            Page page = open(path);
            soft.assertThat(page.status()).as("%s 상태", path).isEqualTo(200);
            Elements empty = page.doc().select("main .empty-state");
            soft.assertThat(empty).as("%s 빈 상태", path).hasSize(1);
            soft.assertThat(empty.select("img").eachAttr("src"))
                    .as("%s 줍더지", path)
                    .containsExactly("/brand/svg/mole-04-sleepy.svg");
            soft.assertThat(empty.select("p").eachText()).as("%s 안내", path).containsExactly(EMPTY_TEXT);
            soft.assertThat(empty.select("a.button").stream()
                            .map(a -> a.text() + " → " + a.attr("href"))
                            .toList())
                    .as("%s 버튼", path)
                    .containsExactly("구독하기 → /subscribe");
            soft.assertThat(page.doc().select(".day-row, .repo-row, form.archive-search"))
                    .as("%s 날짜·레포 줄과 찾기 폼", path)
                    .isEmpty();
        }
        soft.assertAll();
    }

    // ── 준비 ───────────────────────────────────────────────────

    /**
     * 11/29 {@link #BASE} 10개, 11/30 1위에 {@link #KEEPER}, 12/1은 11/30과 같은 탑10(새로 들어온 레포 0개), 12/2 4~6위에 {@link #NINJA}·
     * {@link #BOX}·{@link #SOLO}. 그 뒤 세 레포의 정보를 받고 11/30부터 소개한 레포의 설명을 쓴다. {@link #SOLO}는 언어가 없고 정보도 받지 못한다.
     */
    private void publishFourDays() throws Exception {
        days.runDay(NOV_29, list(BASE));
        List<String> top = new ArrayList<>(BASE);
        top.set(0, KEEPER);
        days.runDay(NOV_30, list(top));
        days.runDay(DEC_1, list(top));
        top.set(3, NINJA);
        top.set(4, BOX);
        top.set(5, SOLO);
        List<TrendingItem> last = new ArrayList<>(list(top));
        last.set(3, item(4, NINJA, "Rust", 70_000));
        last.set(4, item(5, BOX, "Python", 12_000));
        last.set(5, item(6, SOLO, null, 999));
        days.runDay(DEC_2, last);

        givenInfo(KEEPER, "Rust", 45_299);
        givenInfo(NINJA, "Rust", 71_999);
        givenInfo(BOX, "Python", 12_345);
        refreshRepoInfo();

        llm.reset();
        givenDescription(
                KEEPER,
                Description.of("추억을 모아 두는 도구", DescriptionCategory.MEDIA)
                        .withFeatures(List.of("사진 자동 백업", "날짜별 정리", "중복 찾기")));
        givenDescription(NINJA, Description.of("문서 변환기", DescriptionCategory.DOCS));
        givenDescription(
                BOX,
                Description.of("도구 상자", DescriptionCategory.DEV_TOOLS).withFeatures(List.of("설정 백업", "명령 모음", "되돌리기")));
        givenDescription(SOLO, Description.of("혼자 쓰는 도구", DescriptionCategory.OTHER));
        clock.set(DEC_2, LocalTime.of(8, 30));
        assertThat(describeJob(NOV_30).run()).as("레포 설명 작업이 돌았다").isPresent();
    }

    private void givenInfo(String repo, String language, int stars) {
        repoInfo.givenRepo(
                repo,
                FakeRepoInfoClient.Response.of(repo).withLanguage(language).withStars(stars));
    }

    private static TrendingItem item(int rank, String repo, @Nullable String language, int stars) {
        return new TrendingItem(rank, repo, "Description of " + repo, language, stars, 100);
    }

    // ── 도우미 ──────────────────────────────────────────────────

    private static String dayRow(Element row) {
        return String.join(
                " | ",
                row.select(".day-cell").text(),
                row.select(".day-row__date").text(),
                row.select(".day-row__count").text(),
                row.select(".day-row__line").text());
    }

    private static List<String> meta(Page page, String repo) {
        return page.row(repo).select(".repo-meta__item").eachText();
    }

    /** 언어 점 클래스와 언어 이름. 언어 칸이 없으면 빈 글자. */
    private static String languageDot(@Nullable Element root) {
        assertThat(root).as("언어 칸이 놓이는 자리").isNotNull();
        Elements language = root.select(".repo-meta__item:has(.lang-dot)");
        return (language.select(".lang-dot").attr("class") + " " + language.text()).strip();
    }

    private Map<String, Object> stored(String repo) {
        return jdbc.queryForMap("""
                select r.stars, r.language, d.category
                from repository r left join repo_description d on d.repo_id = r.id and d.is_current
                where r.full_name = ?
                """, repo);
    }

    private static Map<String, Object> storedRow(
            @Nullable Integer stars, @Nullable String language, @Nullable String category) {
        Map<String, Object> row = new HashMap<>();
        row.put("stars", stars);
        row.put("language", language);
        row.put("category", category);
        return row;
    }
}
