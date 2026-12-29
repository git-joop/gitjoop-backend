package com.gitjoop.acceptance.repoarchive;

import static com.gitjoop.acceptance.support.MultiDayRunner.list;
import static com.gitjoop.acceptance.support.MultiDayRunner.names;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import com.gitjoop.acceptance.support.FakeRepoInfoClient;
import com.gitjoop.acceptance.support.MailLinks;
import com.gitjoop.acceptance.support.MultiDayRunner;
import com.gitjoop.acceptance.support.RecordingMailSender.SentMail;
import com.gitjoop.batch.schedule.DailyBatchRunner;
import com.gitjoop.core.describe.DescriptionCategory;
import com.gitjoop.mail.send.OutgoingMail;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import org.assertj.core.api.SoftAssertions;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Element;
import org.jsoup.select.Elements;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * TE-041 분류 아이콘 타일 인수 테스트 (F-013, F-046, DEC-60, DESIGN.md §11.3 "분류 타일", 02-architecture.md §6.7 {@code TileView}).
 *
 * <p>DB에 넣은 레포로 레포 아카이브(W13)와 레포 상세(W10)의 비슷한 저장소를 그려, 타일이 그 레포의 저장된 분류를 따르는지 본다. 레포 설명은 실제
 * 레포 설명 작업을 가짜 AI 응답으로 돌려 만든다. 색 값·대비·라이선스와 아이콘이 원본 파일과 같은지는 FE-061의 web 테스트와
 * {@code design/ThemeTokenAcceptanceTest}·{@code design/WebAssetsAcceptanceTest}가 본다. 레포 이미지가 있거나 숨긴 레포의 머리에 타일이 없는
 * 것은 {@link RepoInfoRefreshAcceptanceTest}가 본다.
 */
@DisplayName("분류 아이콘 타일")
class CategoryTileAcceptanceTest extends RepoArchiveAcceptanceSupport {

    /** 레포 설명 작업이 보는 첫날. {@link #BARE}는 이보다 앞에만 소개되어 레포 설명이 없다. */
    private static final LocalDate SINCE = LocalDate.of(2026, 11, 20);

    private static final String BARE = "shelf/bare";

    /** 분류 하나와 그 분류의 레포, 클래스에 쓰는 코드, 화면 글자. */
    private record Sample(String repo, DescriptionCategory category, String code, String label) {}

    private static final List<Sample> SAMPLES = List.of(
            new Sample("shelf/one", DescriptionCategory.AI_LLM, "ai-llm", "AI·LLM"),
            new Sample("shelf/two", DescriptionCategory.DOCS, "docs", "문서·글"),
            new Sample("shelf/three", DescriptionCategory.MEDIA, "media", "사진·미디어"),
            new Sample("shelf/four", DescriptionCategory.DEV_TOOLS, "dev-tools", "개발 도구"),
            new Sample("shelf/five", DescriptionCategory.AUTOMATION, "automation", "자동화"),
            new Sample("shelf/six", DescriptionCategory.SECURITY, "security", "보안·암호"),
            new Sample("shelf/seven", DescriptionCategory.COLLAB, "collab", "협업"),
            new Sample("shelf/eight", DescriptionCategory.OTHER, "other", "기타"));

    @Autowired
    private DailyBatchRunner runner;

    // ── 목록 ───────────────────────────────────────────────────

    @Test
    @DisplayName("TE-041 목록 (F-046, DEC-60): 줄마다 타일이 1개이고 클래스가 저장된 분류를 따르며, 아이콘은 분류 8개가 서로 다르고 분류 없는 레포는 기타와 같다")
    void everyRowHasTheTileOfItsCategory() throws Exception {
        publishShelf();

        Page page = open("/archive");

        assertThat(page.rowNames())
                .containsExactlyInAnyOrderElementsOf(shelfCodes().keySet());
        SoftAssertions soft = new SoftAssertions();
        shelfCodes().forEach((repo, code) -> assertTile(soft, repo, page.row(repo), code));
        soft.assertThat(page.doc().select(".tile")).as("줄 밖에는 타일이 없다").hasSize(9);
        soft.assertThat(SAMPLES.stream().map(s -> iconPaths(page.row(s.repo()))).toList())
                .as("분류 8개의 아이콘 path")
                .doesNotHaveDuplicates()
                .allSatisfy(paths -> assertThat(paths).isNotEmpty().doesNotContain(""));
        soft.assertThat(tileHtml(page.row(BARE)))
                .as("분류 없는 레포의 타일은 기타 타일과 같다")
                .isEqualTo(tileHtml(page.row("shelf/eight")));
        soft.assertAll();
    }

    @Test
    @DisplayName("TE-041 분류 글자 (F-046, DEC-60): 분류가 있는 줄에는 분류 이름이 글자로 있고, 분류 없는 줄에는 '기타'도 다른 분류 이름도 없다")
    void categoryNameStaysAsText() throws Exception {
        publishShelf();

        Page page = open("/archive");

        SoftAssertions soft = new SoftAssertions();
        for (Sample sample : SAMPLES) {
            soft.assertThat(page.row(sample.repo()).select(".repo-row__tag").eachText())
                    .as("%s 분류 글자", sample.repo())
                    .containsExactly(sample.label());
        }
        Element bare = page.row(BARE);
        soft.assertThat(bare.select(".repo-meta__item").eachText())
                .as("분류 없는 줄의 작은 글자: 별 수, 언어, 마지막 소개뿐")
                .containsExactly("9,900", "TypeScript", "마지막 소개 2026년 11월 15일");
        soft.assertThat(bare.text())
                .as("분류 없는 줄의 글자")
                .doesNotContain(SAMPLES.stream().map(Sample::label).toArray(String[]::new));
        soft.assertAll();
    }

    @Test
    @DisplayName("TE-041 분류 글자 (F-046, F-047): 분류로 거르거나 검색해도 타일이 그 레포의 분류와 같다")
    void tileFollowsTheRepoWhenFilteredOrSearched() throws Exception {
        publishShelf();

        SoftAssertions soft = new SoftAssertions();
        for (Sample sample : SAMPLES) {
            for (String path :
                    List.of("/archive?cat=" + sample.code(), "/archive?q=shelf&sort=name&cat=" + sample.code())) {
                Page filtered = open(path);
                assertThat(filtered.rowNames()).as(path).containsExactly(sample.repo());
                assertTile(soft, path, filtered.row(sample.repo()), sample.code());
            }
        }
        Page byName = open("/archive?q=shelf");
        assertThat(byName.rowNames())
                .as("이름으로 찾기: 분류 없는 레포도 나온다")
                .containsExactlyInAnyOrderElementsOf(shelfCodes().keySet());
        shelfCodes().forEach((repo, code) -> assertTile(soft, "이름으로 찾은 " + repo, byName.row(repo), code));

        Page byFeature = open("/archive?q=기본");
        assertThat(byFeature.rowNames())
                .as("레포 설명의 글로 찾기")
                .containsExactlyInAnyOrderElementsOf(
                        SAMPLES.stream().map(Sample::repo).toList());
        for (Sample sample : SAMPLES) {
            Element row = byFeature.row(sample.repo());
            soft.assertThat(row.select(".repo-row__hit"))
                    .as("%s 걸린 곳 한 줄", sample.repo())
                    .hasSize(1);
            assertTile(soft, "설명으로 찾은 " + sample.repo(), row, sample.code());
        }
        soft.assertAll();
    }

    // ── 비슷한 저장소 ───────────────────────────────────────────

    @Test
    @DisplayName("TE-041 비슷한 저장소 (F-013, DEC-60): 토픽이나 언어로 고른 다른 분류의 레포와 레포 설명이 없는 레포의 타일이 보고 있는 레포가 아니라 각 레포의 분류를 따른다")
    void similarReposHaveTheirOwnTiles() throws Exception {
        publishDay(SINCE.minusDays(5), "near/bare");
        publishDay(SINCE, "near/main", "near/topic", "near/language", "near/far");
        givenInfo("near/main", "Go", "cli", "lint");
        givenInfo("near/topic", "Rust", "cli", "lint");
        givenInfo("near/bare", "Rust", "cli");
        givenInfo("near/language", "Go");
        givenInfo("near/far", "Zig");
        givenDescription("near/main", Description.of("보고 있는 레포", DescriptionCategory.AI_LLM));
        givenDescription("near/topic", Description.of("토픽이 같은 레포", DescriptionCategory.SECURITY));
        givenDescription("near/language", Description.of("언어가 같은 레포", DescriptionCategory.MEDIA));
        givenDescription("near/far", Description.of("겹치는 것이 없는 레포", DescriptionCategory.DOCS));
        describe(4);

        Page main = open("/repos/near/main");
        assertThat(main.doc().select(".repo-head__tag").text()).isEqualTo("AI·LLM");
        assertSimilar(main, similar("near/topic", "security", "near/bare", "other", "near/language", "media"));
        assertSimilar(open("/repos/near/topic"), similar("near/main", "ai-llm", "near/bare", "other"));
        assertSimilar(open("/repos/near/bare"), similar("near/main", "ai-llm", "near/topic", "security"));

        Page archive = open("/archive");
        for (Element link : main.doc().select(".similar-list__link")) {
            String repo = link.select(".similar-list__name").text();
            assertThat(tileHtml(link)).as("%s 타일은 레포 아카이브와 같다", repo).isEqualTo(tileHtml(archive.row(repo)));
        }
    }

    // ── 접근성 ─────────────────────────────────────────────────

    @Test
    @DisplayName("TE-041 접근성 (DEC-60): 레포 아카이브와 비슷한 저장소의 모든 타일이 aria-hidden=\"true\"이고 타일 안에 글자나 읽을 이름이 없다")
    void tilesAreDecoration() throws Exception {
        publishShelf();

        Map<String, Integer> tileCounts = new LinkedHashMap<>();
        tileCounts.put("/archive", 9);
        tileCounts.put("/repos/shelf/one", 3);
        SoftAssertions soft = new SoftAssertions();
        for (Map.Entry<String, Integer> screen : tileCounts.entrySet()) {
            Elements tiles = open(screen.getKey()).doc().select(".tile");
            assertThat(tiles).as("%s 타일 수", screen.getKey()).hasSize(screen.getValue());
            for (Element tile : tiles) {
                soft.assertThat(tile.attr("aria-hidden"))
                        .as("%s %s aria-hidden", screen.getKey(), tile.className())
                        .isEqualTo("true");
                soft.assertThat(tile.wholeText().strip())
                        .as("%s %s 글자", screen.getKey(), tile.className())
                        .isEmpty();
                soft.assertThat(tile.select("[aria-label], [aria-labelledby], [title], [alt], title, desc, text"))
                        .as("%s %s 읽을 이름", screen.getKey(), tile.className())
                        .isEmpty();
            }
        }
        soft.assertAll();
    }

    // ── 넣지 않는 곳 ────────────────────────────────────────────

    @Test
    @DisplayName("TE-041 넣지 않는 곳 (DEC-60): 분류가 저장된 레포가 실린 정기·환영 메일의 HTML과 텍스트에 타일이 없다")
    void mailsHaveNoTile() throws Exception {
        MultiDayRunner days = new MultiDayRunner(clock, trending, github, llm, mailSender, runner, jdbc);
        List<String> top = new ArrayList<>(names("post", "k", 10));
        days.runDay(SINCE, list(top));
        llm.reset();
        for (int i = 0; i < top.size(); i++) {
            givenDescription(
                    top.get(i),
                    Description.of(
                            "메일에 실린 레포 " + i, SAMPLES.get(i % SAMPLES.size()).category()));
        }
        describe(10);
        OutgoingMail welcome = subscribeAndReceiveWelcome("tile-reader@example.com");
        List<String> icons = SAMPLES.stream()
                .map(s -> archiveIcon(s.code()))
                .flatMap(List::stream)
                .toList();
        List<String> next = new ArrayList<>(top);
        next.set(0, "post/fresh");
        days.runDay(SINCE.plusDays(1), list(next));
        OutgoingMail daily = days.mailOn(SINCE.plusDays(1));

        SoftAssertions soft = new SoftAssertions();
        assertMailHasNoTile(soft, "환영 메일", welcome, top, icons);
        assertMailHasNoTile(soft, "정기 메일", daily, next, icons);
        soft.assertAll();
    }

    @Test
    @DisplayName("TE-041 넣지 않는 곳 (DEC-60): 관리 화면 A6·A7과 저장소 상세의 머리에 타일이 없다")
    void adminScreensAndRepoHeadHaveNoTile() throws Exception {
        publishShelf();
        List<String> icons = SAMPLES.stream()
                .map(s -> archiveIcon(s.code()))
                .flatMap(List::stream)
                .toList();

        SoftAssertions soft = new SoftAssertions();
        Page a6 = Page.of(getOnAdminPort("/admin/repos"));
        assertThat(a6.doc().select("table.repo-list tbody a").eachText())
                .as("A6에 레포가 모두 있다")
                .containsExactlyInAnyOrderElementsOf(shelfCodes().keySet());
        assertNoTile(soft, "A6", a6.doc(), icons);
        for (Sample sample : SAMPLES) {
            assertThat(adminDescription(sample.repo()))
                    .as("A7 %s 분류", sample.repo())
                    .containsEntry("분류", List.of(sample.label()));
        }
        for (String repo : shelfCodes().keySet()) {
            Page a7 = Page.of(getOnAdminPort("/admin/repos/" + repo));
            assertThat(a7.doc().select("main h1").text()).as("A7 제목").isEqualTo(repo);
            assertNoTile(soft, "A7 " + repo, a7.doc(), icons);

            Page detail = open("/repos/" + repo);
            Elements head = detail.doc().select("main .repo-head");
            assertThat(head).as("%s 상세의 머리", repo).hasSize(1);
            assertThat(head.select(".repo-head__name").text()).isEqualTo(repo);
            assertNoTile(soft, repo + " 상세의 머리", head.getFirst(), icons);
            soft.assertThat(detail.doc().select(".tile"))
                    .as("%s 상세의 타일은 비슷한 저장소에만 있다", repo)
                    .isNotEmpty()
                    .isEqualTo(detail.doc().select(".similar-list .tile"));
        }
        soft.assertAll();
    }

    // ── AI ────────────────────────────────────────────────────

    @Test
    @DisplayName("TE-041 AI (DEC-60): 타일이 있는 화면과 관리 화면을 여는 동안 AI 호출이 0번이고 저장된 분류와 호출 기록이 바뀌지 않는다")
    void openingScreensNeverCallsAi() throws Exception {
        publishShelf();
        assertThat(llm.requests()).as("준비: 레포 설명 작업은 가짜 AI를 불렀다").hasSize(8);
        List<Map<String, Object>> descriptionsBefore = descriptionRows();
        List<Map<String, Object>> callsBefore = descriptionCallRows();
        assertThat(descriptionsBefore)
                .extracting(row -> row.get("full_name") + " " + row.get("category"))
                .containsExactlyInAnyOrderElementsOf(
                        SAMPLES.stream().map(s -> s.repo() + " " + s.category()).toList());
        assertThat(callsBefore).hasSize(8);
        llm.reset();

        List<String> paths = new ArrayList<>(List.of("/archive", "/archive?q=shelf"));
        SAMPLES.forEach(s -> paths.add("/archive?cat=" + s.code()));
        shelfCodes().keySet().forEach(repo -> paths.add("/repos/" + repo));
        for (String path : paths) {
            Page page = open(path);
            assertThat(page.status()).as(path).isEqualTo(200);
            assertThat(page.doc().select(".tile")).as("%s 타일", path).isNotEmpty();
        }
        assertThat(getOnAdminPort("/admin/repos").getResponse().getStatus()).isEqualTo(200);
        assertThat(getOnAdminPort("/admin/repos/" + BARE).getResponse().getStatus())
                .isEqualTo(200);

        assertThat(llm.requests()).as("화면을 여는 동안의 AI 호출").isEmpty();
        assertThat(descriptionRows()).as("저장된 레포 설명").isEqualTo(descriptionsBefore);
        assertThat(descriptionCallRows()).as("레포 설명 호출 기록").isEqualTo(callsBefore);
    }

    // ── 준비 ───────────────────────────────────────────────────

    /** 분류 8개의 레포({@link #SAMPLES})와 레포 설명이 없는 {@link #BARE}. */
    private void publishShelf() {
        publishDay(SINCE.minusDays(5), BARE);
        publishDay(SINCE, SAMPLES.stream().map(Sample::repo).toArray(String[]::new));
        for (Sample sample : SAMPLES) {
            givenDescription(sample.repo(), Description.of("선반에 놓인 레포", sample.category()));
        }
        describe(8);
    }

    /** {@link #publishShelf}의 레포 → 타일의 분류 코드. */
    private static Map<String, String> shelfCodes() {
        Map<String, String> codes = new LinkedHashMap<>();
        SAMPLES.forEach(s -> codes.put(s.repo(), s.code()));
        codes.put(BARE, "other");
        return codes;
    }

    private void describe(int created) {
        clock.set(SINCE, LocalTime.of(8, 30));
        assertThat(describeJob(SINCE).run().orElseThrow().created())
                .as("새로 쓴 레포 설명 수")
                .isEqualTo(created);
    }

    private void givenInfo(String repo, String language, String... topics) {
        repoInfo.givenRepo(
                repo,
                FakeRepoInfoClient.Response.of(repo).withLanguage(language).withTopics(List.of(topics)));
    }

    /** 신청 → 인증 메일의 링크 → 확인까지 마치고 받은 환영 메일. */
    private OutgoingMail subscribeAndReceiveWelcome(String email) throws Exception {
        mvc.perform(post("/subscribe").param("email", email).param("consent", "true"))
                .andReturn();
        List<SentMail> verification = mailSender.sentTo(email);
        assertThat(verification).as("인증 메일").hasSize(1);
        Matcher token =
                MailLinks.VERIFY_URL.matcher(verification.getFirst().mail().text());
        assertThat(token.find()).as("인증 주소").isTrue();
        mvc.perform(post("/subscribe/verify").param("token", token.group(1))).andReturn();
        List<OutgoingMail> welcome = mailSender.sentTo(email).stream()
                .map(SentMail::mail)
                .filter(m -> m.subject().equals("[깃줍] 구독을 환영해요"))
                .toList();
        assertThat(welcome).as("환영 메일").hasSize(1);
        return welcome.getFirst();
    }

    private List<Map<String, Object>> descriptionRows() {
        return jdbc.queryForList("""
                select r.full_name, d.id, d.kind, d.category, d.summary, d.is_current, d.created_at
                from repo_description d join repository r on r.id = d.repo_id
                order by d.id
                """);
    }

    private List<Map<String, Object>> descriptionCallRows() {
        return jdbc.queryForList(
                "select id, repo_id, kind, status, description_id, created_at from repo_description_call order by id");
    }

    // ── 확인 ───────────────────────────────────────────────────

    /** {@code root} 안에 타일이 하나이고, 클래스가 {@code tile tile--{code}}이며, 아이콘 그림이 있다. */
    private static void assertTile(SoftAssertions soft, String where, Element root, String code) {
        soft.assertThat(root.select(".tile").eachAttr("class"))
                .as("%s 타일의 클래스", where)
                .containsExactly("tile tile--" + code);
        soft.assertThat(iconPaths(root)).as("%s 아이콘 path", where).isNotEmpty();
    }

    /** {@code root} 안 타일 아이콘의 {@code path} {@code d}, 순서대로. */
    private static List<String> iconPaths(Element root) {
        return root.select(".tile svg path").eachAttr("d");
    }

    private static String tileHtml(Element root) {
        Elements tiles = root.select(".tile");
        assertThat(tiles).as("타일 1개").hasSize(1);
        return tiles.getFirst().outerHtml();
    }

    /** 레포 아카이브에서 그 분류로 거른 첫 줄의 아이콘 {@code path}. 비어 있으면 실패한다. */
    private List<String> archiveIcon(String code) {
        try {
            Element row = open("/archive?cat=" + code).doc().selectFirst("li.repo-row");
            assertThat(row).as("분류 %s의 줄", code).isNotNull();
            assertThat(iconPaths(row)).as("분류 %s의 아이콘", code).isNotEmpty();
            return iconPaths(row);
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    /** 기대하는 비슷한 저장소: 레포, 분류 코드 순서로 준다. */
    private static List<String> similar(String... repoAndCode) {
        List<String> expected = new ArrayList<>();
        for (int i = 0; i < repoAndCode.length; i += 2) {
            expected.add(repoAndCode[i] + " → tile tile--" + repoAndCode[i + 1]);
        }
        return expected;
    }

    private static void assertSimilar(Page page, List<String> expected) {
        assertThat(page.doc().select(".similar-list__link").stream()
                        .map(link -> link.select(".similar-list__name").text() + " → "
                                + link.select(".tile").attr("class"))
                        .toList())
                .as("비슷한 저장소와 타일")
                .isEqualTo(expected);
        assertThat(page.doc().select(".similar-list .tile svg"))
                .as("비슷한 저장소의 아이콘 수")
                .hasSize(expected.size());
    }

    /** 타일 클래스도, 분류 아이콘의 {@code path}도 없다. */
    private static void assertNoTile(SoftAssertions soft, String where, Element root, List<String> icons) {
        soft.assertThat(root.select("[class*=tile]")).as("%s 타일", where).isEmpty();
        soft.assertThat(root.select("path").eachAttr("d"))
                .as("%s 분류 아이콘", where)
                .doesNotContainAnyElementsOf(icons);
    }

    private static void assertMailHasNoTile(
            SoftAssertions soft, String where, OutgoingMail mail, List<String> repos, List<String> icons) {
        Element html = Jsoup.parse(mail.html());
        assertThat(html.text()).as("%s HTML의 레포", where).contains(repos);
        assertThat(mail.text()).as("%s 텍스트의 레포", where).contains(repos);
        assertNoTile(soft, where + " HTML", html, icons);
        soft.assertThat(html.select("svg")).as("%s HTML의 svg", where).isEmpty();
        soft.assertThat(mail.text()).as("%s 텍스트", where).doesNotContain("tile", "<svg", "<span");
        soft.assertThat(mail.text()).as("%s 텍스트의 아이콘", where).doesNotContain(icons.toArray(String[]::new));
    }
}
