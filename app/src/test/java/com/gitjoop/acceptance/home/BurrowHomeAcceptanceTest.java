package com.gitjoop.acceptance.home;

import static com.gitjoop.acceptance.support.MultiDayRunner.list;
import static com.gitjoop.acceptance.support.MultiDayRunner.names;
import static com.gitjoop.acceptance.support.MultiDayRunner.promptKey;
import static com.gitjoop.acceptance.support.MultiDayRunner.returnAnalysis;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import com.gitjoop.acceptance.design.DesignAcceptanceSupport;
import com.gitjoop.acceptance.support.FakeGitHubClient.RepoResponse;
import com.gitjoop.acceptance.support.FakeLlmClient.Behavior;
import com.gitjoop.acceptance.support.MailLinks;
import com.gitjoop.batch.collect.TrendingItem;
import com.gitjoop.batch.detail.GitHubRelease;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import org.assertj.core.api.SoftAssertions;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.jsoup.select.Elements;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/**
 * TE-026 땅굴 첫 화면 인수 테스트 (F-029, F-001, DEC-32, DEC-44, 04-ui-design.md §7.2, 02-architecture.md §6.3 {@code latest}).
 *
 * <p>며칠치 하루 배치를 가짜 Trending·GitHub·AI로 돌려 DB부터 W1까지 본다. 이미 다른 테스트가 보는 것은 여기서 다시 보지 않는다:
 *
 * <ul>
 *   <li>구역 순서, 순위별 줍더지 그림: {@link HomeDesignAcceptanceTest}, {@code design/EntryFaceAcceptanceTest}</li>
 *   <li>새로 들어온 레포가 0개인 날의 제목 10개와 링크: {@code web/NewEntryWebAcceptanceTest}</li>
 *   <li>두 폼의 응답(303 → W3)과 인증 메일 1통: {@link HomeDesignAcceptanceTest}</li>
 *   <li>모든 공개 화면의 머리·꼬리말·{@code burrow}: {@code design/PublicScreensAcceptanceTest}</li>
 * </ul>
 */
@DisplayName("F-029 땅굴 첫 화면")
class BurrowHomeAcceptanceTest extends DesignAcceptanceSupport {

    private static final LocalDate DEC_1 = LocalDate.of(2026, 12, 1);
    private static final LocalDate DEC_12 = LocalDate.of(2026, 12, 12);
    private static final LocalDate DEC_13 = LocalDate.of(2026, 12, 13);

    private static final String NO_HOOK = "소개 글을 준비하지 못했어요";

    private static final String FRESH_SHORT = "fresh/short";
    private static final String FRESH_PICK = "fresh/pick";
    private static final String FRESH_LATER = "fresh/later";
    private static final String BACK = "back/again";
    private static final String SHORT_ONLY = "short/only";
    private static final String NO_LANGUAGE = "keep/nolang";

    private static final String BACK_RECENT_HOOK = "두 번째로 주웠을 때의 제목";
    private static final String ONE_LINER = "회의 녹음에서 할 일을 찾아 줘요.";
    private static final String EASY_1 = "회의를 녹음해 두면 할 일을 뽑아 주는 도구예요.";
    private static final String EASY_2 = "비유하면 회의마다 따라오는 서기와 같아요.";
    private static final String REASON = "다른 도구와 달리 한국어 문서도 그대로 읽어요.";

    /** 12/13 탑10: 1·4·7위만 새로 들어온 레포이고 1위는 짧은 소개다. 값은 그 앞 날과 모두 다르다. */
    private static final List<TrendingItem> MIXED_DAY = List.of(
            row(1, FRESH_SHORT, "Python", 45_000, 2_100),
            row(2, BACK, "Rust", 30_500, 900),
            row(3, "keep/a", "Go", 28_000, 800),
            row(4, FRESH_PICK, "Rust", 71_234, 753),
            row(5, SHORT_ONLY, "Python", 9_800, 1_204),
            row(6, NO_LANGUAGE, null, 12_345, 310),
            row(7, FRESH_LATER, "Rust", 8_120, 295),
            row(8, "keep/b", "Python", 22_000, 201),
            row(9, "keep/c", "Kotlin", 5_005, 150),
            row(10, "keep/d", "Zig", 999, 88));

    /** 12/13의 작은 글자 줄(언어·총 스타·오늘), 4위부터. */
    private static final List<List<String>> MIXED_META = List.of(
            List.of("Rust", "스타 71.2k", "오늘 +753"),
            List.of("Python", "스타 9,800", "오늘 +1,204"),
            List.of("스타 12.3k", "오늘 +310"),
            List.of("Rust", "스타 8,120", "오늘 +295"),
            List.of("Python", "스타 22.0k", "오늘 +201"),
            List.of("Kotlin", "스타 5,005", "오늘 +150"),
            List.of("Zig", "스타 999", "오늘 +88"));

    // ── 1. 오늘이 기준 날짜인 날 ─────────────────────────────────

    @Test
    @DisplayName("TE-026 기준1: 오늘 공개된 날이면 판 제목이 '오늘 주운 레포'이고 1~3위는 판에, 4~10위는 그 아래에 순위·줍더지와 함께 순위순으로 있다")
    void todayShowsTopTenInRankOrder() throws Exception {
        publishMixedDay();

        Document home = open("/").doc();

        SoftAssertions soft = new SoftAssertions();
        soft.assertThat(home.select(".home-board__title").text()).as("판 제목").isEqualTo("오늘 주운 저장소");
        soft.assertThat(home.select(".home-board__date").text()).as("판 날짜").isEqualTo("12월 13일 (일)");
        soft.assertThat(home.select(".home-board li .home-repo__name").eachText())
                .as("판: 1~3위 레포 이름")
                .containsExactlyElementsOf(repoNames(MIXED_DAY.subList(0, 3)));
        soft.assertThat(home.select(".home-more li .home-repo__name").eachText())
                .as("이런 레포도 주웠어요: 4~10위 레포 이름")
                .containsExactlyElementsOf(repoNames(MIXED_DAY.subList(3, 10)));
        soft.assertThat(home.select(".home-board li .seat__rank, .home-more li .seat__rank")
                        .eachText())
                .as("순위")
                .containsExactly("1위", "2위", "3위", "4위", "5위", "6위", "7위", "8위", "9위", "10위");
        soft.assertThat(home.select(".home-board li img, .home-more li img").stream()
                        .map(img -> img.attr("src") + "|" + img.attr("alt"))
                        .toList())
                .as("순위별 줍더지와 대체 글(1위만)")
                .containsExactly(
                        "/brand/svg/mole-09-cheering.svg|오늘의 1위",
                        "/brand/svg/mole-02-excited.svg|",
                        "/brand/svg/mole-03-surprised.svg|",
                        "/brand/svg/mole-01-basic.svg|",
                        "/brand/svg/mole-08-relieved.svg|",
                        "/brand/svg/mole-04-sleepy.svg|",
                        "/brand/svg/mole-03-surprised.svg|",
                        "/brand/svg/mole-02-excited.svg|",
                        "/brand/svg/mole-01-basic.svg|",
                        "/brand/svg/mole-08-relieved.svg|");
        soft.assertAll();
    }

    @Test
    @DisplayName("TE-026 기준1: 제목은 그날 또는 가장 최근 소개 글 제목이고 없으면 안내 문구이며, 언어·스타는 그날 수집값이고 같은 언어는 언어 점이 같다")
    void titlesAndNumbersComeFromLatestIntroAndThatDaysTrending() throws Exception {
        publishMixedDay();

        Document home = open("/").doc();

        SoftAssertions soft = new SoftAssertions();
        soft.assertThat(home.select(".home-board li h3, .home-more li h3").eachText())
                .as("제목: 짧은 소개뿐인 1·5위는 안내 문구, 2위는 두 번 소개된 레포의 최근 제목")
                .containsExactly(
                        NO_HOOK,
                        BACK_RECENT_HOOK,
                        hookOf("keep/a"),
                        hookOf(FRESH_PICK),
                        NO_HOOK,
                        hookOf(NO_LANGUAGE),
                        hookOf(FRESH_LATER),
                        hookOf("keep/b"),
                        hookOf("keep/c"),
                        hookOf("keep/d"));
        soft.assertThat(metaOf(home)).as("4~10위 언어·총 스타·오늘 받은 스타").isEqualTo(MIXED_META);

        Map<String, String> dots = new LinkedHashMap<>();
        for (Element item : home.select(".home-more li")) {
            String name = item.select(".home-repo__name").text();
            Elements dot = item.select(".lang-dot");
            soft.assertThat(dot).as("%s 언어 점 수", name).hasSize(name.equals(NO_LANGUAGE) ? 0 : 1);
            dots.put(name, dot.attr("class"));
        }
        soft.assertThat(dots.get(FRESH_LATER)).as("Rust 점 클래스").isEqualTo(dots.get(FRESH_PICK));
        soft.assertThat(dots.get("keep/b")).as("Python 점 클래스").isEqualTo(dots.get(SHORT_ONLY));
        soft.assertThat(Arrays.asList(
                        dots.get(FRESH_PICK), dots.get(SHORT_ONLY), dots.get("keep/c"), dots.get("keep/d")))
                .as("Rust·Python·Kotlin·그 밖의 언어는 점 클래스가 서로 다르다")
                .doesNotHaveDuplicates();
        soft.assertAll();
    }

    @Test
    @DisplayName(
            "TE-026 기준1: 소개 글은 전체 소개가 있는 가장 높은 순위의 새 레포 하나이고, AI 응답의 한 줄 소개와 이유가 그대로 있고 쉬운 설명은 없으며 제목은 그날 W9의 그 레포로 간다")
    void storyIsTheHighestNewRepoWithFullIntro() throws Exception {
        publishMixedDay();

        Document home = open("/").doc();

        assertThat(home.select(".home-story__sheet")).as("소개 글 수").hasSize(1);
        Element story = home.select(".home-story__sheet").getFirst();
        SoftAssertions soft = new SoftAssertions();
        soft.assertThat(story.select(".home-story__repo").text())
                .as("1위는 짧은 소개, 2·3위는 계속 있는 레포라 4위")
                .isEqualTo(FRESH_PICK);
        soft.assertThat(story.select(".seat__rank").text()).as("소개 글 순위").isEqualTo("4위");
        soft.assertThat(story.select("h3").text()).as("소개 글 제목").isEqualTo(hookOf(FRESH_PICK));
        soft.assertThat(home.select(".home-story__lead").text())
                .as("설명 글: 기준 날짜만 말한다")
                .isEqualTo("12월 13일 아침에 주운 저장소예요.");
        soft.assertThat(story.select(".home-story__line").eachText())
                .as("한 줄 소개")
                .containsExactly(ONE_LINER);
        soft.assertThat(story.text()).as("메일에 없는 쉬운 설명").doesNotContain(EASY_1, EASY_2);
        soft.assertThat(story.select(".home-story__why").text())
                .as("왜 주목받나요? 상자")
                .isEqualTo("왜 주목받나요? " + REASON);
        soft.assertAll();

        String href = story.select("h3 a").attr("href");
        assertThat(href)
                .as("제목 링크")
                .isEqualTo(MailLinks.BASE_URL + "/archive/" + DEC_13 + "#" + FRESH_PICK.replace("/", "--"));
        Page detail = open(href.substring(MailLinks.BASE_URL.length(), href.indexOf('#')));
        assertThat(detail.status()).as("%s 상태", href).isEqualTo(200);
        Element target = detail.doc().getElementById(href.substring(href.indexOf('#') + 1));
        assertThat(target).as("%s 자리", href).isNotNull();
        assertThat(target.text()).as("%s 자리의 글", href).contains(FRESH_PICK, EASY_1);
    }

    // ── 2. 오늘 새로 들어온 레포가 0개인 날 ─────────────────────────

    @Test
    @DisplayName("TE-026 기준2: 오늘 새로 들어온 레포가 0개면 판 제목이 '최근에 주운 레포'이고 날짜·순서·스타가 모두 그 전 날 것이다")
    void noNewEntryTodayShowsThePreviousDay() throws Exception {
        data.activeSubscriber(SUBSCRIBER);
        List<String> top = names("base", "k", 10);
        runDay(DEC_12, top10(top, 20_000));
        runDay(DEC_13, top10(top.reversed(), 50_000));
        assertThat(introductionOn(DEC_13, top.getFirst())).as("12/13 준비").containsEntry("entry_kind", "STAYING");

        Document home = open("/").doc();

        SoftAssertions soft = new SoftAssertions();
        soft.assertThat(home.select(".home-board__title").text()).as("판 제목").isEqualTo("최근에 주운 저장소");
        soft.assertThat(home.select(".home-board__date").text()).as("판 날짜").isEqualTo("12월 12일 (토)");
        soft.assertThat(home.select(".home-board li .home-repo__name, .home-more li .home-repo__name")
                        .eachText())
                .as("12/12 순위순 10개")
                .containsExactlyElementsOf(top);
        soft.assertThat(metaOf(home))
                .as("12/12 총 스타")
                .hasSize(7)
                .allSatisfy(meta -> assertThat(meta).contains("스타 20.0k"));
        soft.assertAll();
    }

    // ── 3. 공개된 날이 없는 처음 상태 ──────────────────────────────

    @Test
    @DisplayName("TE-026 기준3: 공개된 날이 없으면 판과 두 구역이 없고 첫머리 글, 구독 폼 2개, 땅굴 장면, 자주 묻는 질문 6개가 있다")
    void nothingPublishedYet() throws Exception {
        Page page = open("/");

        assertThat(page.status()).isEqualTo(200);
        Document home = page.doc();
        SoftAssertions soft = new SoftAssertions();
        soft.assertThat(home.select(".home-board, .home-more, .home-story"))
                .as("판·이런 레포도 주웠어요·메일에서는 이렇게 전달해요")
                .isEmpty();
        soft.assertThat(home.select(".home-hero h1").text()).as("첫머리 제목").isEqualTo("매일 아침 8시, GitHub 탑10을 깃줍이 주워 드려요");
        soft.assertThat(home.select(".home-hero__lead").text())
                .as("첫머리 설명")
                .isEqualTo("탑10에 새로 올라온 저장소가 뭘 하는 건지, 왜 뜨는지 한국어로 풀어 드려요. 구독하면 가장 최근 메일부터 바로 보내 드려요.");
        soft.assertThat(home.select("main form[action=/subscribe][method=post]"))
                .as("구독 폼")
                .hasSize(2);
        soft.assertThat(home.select(".home-hero .scene--burrow picture img[src=/brand/svg/scene-burrow-mobile.svg]"))
                .as("땅굴 장면")
                .hasSize(1);
        soft.assertThat(home.select(".home-faq dt").eachText())
                .as("자주 묻는 질문")
                .containsExactly("무료인가요?", "언제 오나요?", "어떤 저장소를 소개하나요?", "글은 누가 쓰나요?", "그만 받고 싶으면요?", "지난 메일은 어디서 보나요?");
        soft.assertThat(home.select(".home-faq dd").eachText())
                .as("자주 묻는 질문의 답")
                .hasSize(6)
                .doesNotContain("");
        soft.assertAll();
    }

    // ── 4. 새로 들어온 레포가 모두 짧은 소개인 날 ───────────────────

    @Test
    @DisplayName("TE-026 기준4: 새로 들어온 레포가 모두 짧은 소개면 판과 4~10위는 있고 '메일에서는 이렇게 전달해요' 구역만 없다")
    void allNewReposAreShort() throws Exception {
        data.activeSubscriber(SUBSCRIBER);
        List<String> before = names("base", "k", 10);
        runDay(DEC_12, list(before));
        List<String> today = new ArrayList<>(before);
        today.set(0, FRESH_SHORT);
        today.set(4, FRESH_LATER);
        runDay(DEC_13, list(today), () -> {
            github.givenFailure(FRESH_SHORT);
            github.givenFailure(FRESH_LATER);
        });
        for (String repo : List.of(FRESH_SHORT, FRESH_LATER)) {
            assertThat(introductionOn(DEC_13, repo))
                    .as("12/13 %s 준비", repo)
                    .containsEntry("entry_kind", "FIRST")
                    .containsEntry("volume", "SHORT");
        }

        Document home = open("/").doc();

        SoftAssertions soft = new SoftAssertions();
        soft.assertThat(home.select(".home-board__title").text()).as("판 제목").isEqualTo("오늘 주운 저장소");
        soft.assertThat(home.select(".home-board li .home-repo__name").eachText())
                .as("판 1~3위")
                .containsExactlyElementsOf(today.subList(0, 3));
        soft.assertThat(home.select(".home-more li .home-repo__name").eachText())
                .as("4~10위")
                .containsExactlyElementsOf(today.subList(3, 10));
        soft.assertThat(home.select("main h2").eachText())
                .as("구역 제목: 소개 글 구역만 없다")
                .containsExactly("오늘 주운 저장소", "이런 저장소도 주웠어요", "자주 묻는 질문", "내일 아침 8시에 만나요");
        soft.assertThat(home.select(".home-story")).as("소개 글 구역").isEmpty();
        soft.assertAll();
    }

    // ── 구독 폼 2개 (F-001) ─────────────────────────────────────

    @Test
    @DisplayName("TE-026 (F-001): 첫 화면의 두 폼은 동의 없이는 신청되지 않고, 동의하면 인증 대기와 동의 일시가 저장되며 인증 메일의 링크로 구독이 끝난다")
    void bothFormsSubscribeLikeTheSubscribePage() throws Exception {
        Elements forms = open("/").doc().select("main form");
        assertThat(forms).as("첫 화면 구독 폼").hasSize(2);

        for (int i = 0; i < forms.size(); i++) {
            String which = (i + 1) + "번째 폼";
            String email = "home-form" + (i + 1) + "@example.com";

            Page rejected = perform(submit(forms.get(i), email, false));
            assertThat(rejected.status()).as("%s 동의 없음", which).isEqualTo(400);
            assertThat(rejected.view()).as("%s 동의 없음 화면", which).isEqualTo("pages/subscribe");
            assertThat(subscribers(email)).as("%s 동의 없음: 저장되지 않음", which).isEmpty();
            assertThat(mailSender.sentTo(email)).as("%s 동의 없음: 메일 없음", which).isEmpty();

            assertThat(perform(submit(forms.get(i), email, true)).status())
                    .as("%s 신청", which)
                    .isEqualTo(303);
            assertThat(subscribers(email)).as("%s 저장", which).singleElement().satisfies(row -> {
                assertThat(row).containsEntry("status", "PENDING");
                assertThat(((Timestamp) row.get("consented_at")).toInstant()).isEqualTo(clock.instant());
            });

            assertThat(mailSender.sentTo(email)).as("%s 인증 메일", which).hasSize(1);
            Matcher token = MailLinks.VERIFY_URL.matcher(
                    mailSender.sentTo(email).getFirst().mail().text());
            assertThat(token.find()).as("%s 인증 메일의 인증 주소", which).isTrue();
            Page verified = perform(post("/subscribe/verify").param("token", token.group(1)));
            assertThat(verified.view()).as("%s 인증", which).isEqualTo("pages/verify-done");
            assertThat(subscribers(email))
                    .as("%s 인증 뒤", which)
                    .singleElement()
                    .satisfies(row -> assertThat(row).containsEntry("status", "ACTIVE"));
        }
    }

    // ── 준비 ───────────────────────────────────────────────────

    /**
     * 12/1 {@link #BACK}을 처음 소개하고, 12/12 README가 바뀌어 다시 돌아온 소개를 하며 {@link #SHORT_ONLY}는 상세 수집 실패로 짧은 소개만
     * 된다. 12/13이 {@link #MIXED_DAY}: {@link #FRESH_SHORT}는 짧은 소개, {@link #FRESH_PICK}은 두 문단과 이유.
     */
    private void publishMixedDay() {
        data.activeSubscriber(SUBSCRIBER);
        List<String> first = new ArrayList<>(names("old", "a", 9));
        first.add(BACK);
        runDay(DEC_1, list(first));

        List<String> second =
                new ArrayList<>(List.of(BACK, SHORT_ONLY, NO_LANGUAGE, "keep/a", "keep/b", "keep/c", "keep/d"));
        second.addAll(names("gone", "g", 3));
        runDay(DEC_12, list(second), () -> {
            github.givenRepo(BACK, RepoResponse.of(BACK).withReadme("# 다시\n\n한국어 지원\n"));
            llm.forPrompt(promptKey(BACK), Behavior.success(returnAnalysis(BACK_RECENT_HOOK, "한국어를 지원해요.", "readme")));
            github.givenFailure(SHORT_ONLY);
        });

        runDay(DEC_13, withRest(MIXED_DAY), () -> {
            github.givenFailure(FRESH_SHORT);
            github.givenRepo(
                    FRESH_PICK,
                    RepoResponse.of(FRESH_PICK)
                            .withReleases(List.of(new GitHubRelease(
                                    "v2.0.0",
                                    "v2.0.0",
                                    "한국어 지원",
                                    "https://github.com/fresh/pick/releases/tag/v2.0.0",
                                    Instant.parse("2026-12-12T00:00:00Z"),
                                    false,
                                    false))));
            llm.forPrompt(promptKey(FRESH_PICK), Behavior.success(pickAnalysis()));
        });

        assertIntro(DEC_12, BACK, "RETURNED", "RETURN");
        assertIntro(DEC_12, SHORT_ONLY, "FIRST", "SHORT");
        assertIntro(DEC_13, FRESH_SHORT, "FIRST", "SHORT");
        assertIntro(DEC_13, FRESH_PICK, "FIRST", "FULL");
        assertIntro(DEC_13, FRESH_LATER, "FIRST", "FULL");
        for (String repo : List.of(BACK, SHORT_ONLY, NO_LANGUAGE, "keep/a", "keep/b", "keep/c", "keep/d")) {
            assertIntro(DEC_13, repo, "STAYING", "LINE");
        }
    }

    private void assertIntro(LocalDate date, String repo, String kind, String volume) {
        assertThat(introductionOn(date, repo))
                .as("%s %s 준비: 구분·분량", date, repo)
                .containsEntry("entry_kind", kind)
                .containsEntry("volume", volume);
    }

    private static String pickAnalysis() {
        return """
                {"hook":"%s","oneLiner":"%s","easyExplanation":"%s\\n\\n%s","reason":"%s",\
                "detail":{"overview":["자세한 설명"],\
                "sections":[{"title":"이렇게 써요","blocks":[{"type":"paragraph","text":"명령 하나로 시작해요"}]}],"extras":[],"recentChanges":[],"who":[],"notes":[]}}""".formatted(hookOf(FRESH_PICK), ONE_LINER, EASY_1, EASY_2, REASON);
    }

    private static TrendingItem row(
            int rank, String fullName, @Nullable String language, int totalStars, int todayStars) {
        return new TrendingItem(rank, fullName, "Description of " + fullName, language, totalStars, todayStars);
    }

    /** 이름 순서대로 1~10위이고 총 스타가 모두 {@code totalStars}인 하루. */
    private static List<TrendingItem> top10(List<String> repos, int totalStars) {
        List<TrendingItem> items = new ArrayList<>();
        for (String repo : repos) {
            items.add(row(items.size() + 1, repo, "Java", totalStars, 100));
        }
        return withRest(items);
    }

    /** 11위 아래를 {@code list}의 채움 레포로 채운다. */
    private static List<TrendingItem> withRest(List<TrendingItem> top10) {
        List<TrendingItem> items = new ArrayList<>(top10);
        items.addAll(list(repoNames(top10)).subList(10, 25));
        return List.copyOf(items);
    }

    private static List<String> repoNames(List<TrendingItem> items) {
        return items.stream().map(TrendingItem::fullName).toList();
    }

    private static List<List<String>> metaOf(Document home) {
        return home.select(".home-more li").stream()
                .map(item -> item.select(".repo-meta__item").eachText())
                .toList();
    }

    private static MockHttpServletRequestBuilder submit(Element form, String email, boolean consent) {
        Element emailInput = form.selectFirst("input[type=email]");
        Element consentInput = form.selectFirst("input[type=checkbox]");
        assertThat(emailInput).as("이메일 칸").isNotNull();
        assertThat(consentInput).as("동의 칸").isNotNull();
        MockHttpServletRequestBuilder request = post(form.attr("action")).param(emailInput.attr("name"), email);
        return consent ? request.param(consentInput.attr("name"), consentInput.attr("value")) : request;
    }

    private List<Map<String, Object>> subscribers(String email) {
        return jdbc.queryForList("select status, consented_at from subscriber where email = ?", email);
    }
}
