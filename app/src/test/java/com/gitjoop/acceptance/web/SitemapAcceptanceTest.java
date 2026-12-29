package com.gitjoop.acceptance.web;

import static com.gitjoop.acceptance.support.MultiDayRunner.concat;
import static com.gitjoop.acceptance.support.MultiDayRunner.list;
import static com.gitjoop.acceptance.support.MultiDayRunner.names;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

import com.gitjoop.acceptance.support.MailLinks;
import com.gitjoop.acceptance.support.MultiDayRunner;
import com.gitjoop.acceptance.support.TestData.SnapshotRef;
import com.gitjoop.acceptance.support.TrendingFixtures;
import com.gitjoop.batch.schedule.DailyBatchRunner;
import com.gitjoop.core.run.DailyRunStatus;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;
import javax.xml.parsers.DocumentBuilderFactory;
import org.assertj.core.api.SoftAssertions;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.mock.web.MockHttpServletResponse;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;

/**
 * TE-047: 사이트맵과 robots.txt를 실제 하루 배치로 만든 DB와 앱 전체로 본다 (F-064, DEC-64, 02-architecture.md §6.8).
 *
 * <p>공개 상태별 경계, {@code lastmod}의 세부, XML 이스케이프는 {@code SitemapQueryTest}·{@code SitemapControllerTest}가, 실제 관리
 * 커넥터의 404는 {@code AdminPortServerTest}가 본다.
 */
class SitemapAcceptanceTest extends WebAcceptanceSupport {

    private static final LocalDate DEC_1 = LocalDate.of(2026, 12, 1);
    private static final LocalDate DEC_2 = LocalDate.of(2026, 12, 2);
    private static final LocalDate DEC_8 = LocalDate.of(2026, 12, 8);
    private static final LocalDate UNSENT_DAY = LocalDate.of(2026, 12, 9);

    private static final String RETURNING = "back/again";
    private static final String UNSENT_REPO = "hidden/only";
    private static final List<String> BASE = names("base", "k", 8);

    /** 사이트맵의 {@code url} 하나. {@code lastmod}가 없으면 빈 글자. */
    private record Entry(String loc, String lastmod) {

        static Entry of(String path, LocalDate lastmod) {
            return new Entry(MailLinks.BASE_URL + path, lastmod.toString());
        }

        String path() {
            assertThat(loc).startsWith(MailLinks.BASE_URL + "/");
            return loc.substring(MailLinks.BASE_URL.length());
        }
    }

    @Autowired
    private DailyBatchRunner runner;

    private MultiDayRunner days;

    @BeforeEach
    void multiDayRunner() {
        days = new MultiDayRunner(clock, trending, github, llm, mailSender, runner, jdbc);
    }

    private MockHttpServletResponse response(String path) throws Exception {
        return mvc.perform(get(path)).andReturn().getResponse();
    }

    private List<Entry> sitemap() throws Exception {
        return entries(response("/sitemap.xml"));
    }

    private static List<Entry> entries(MockHttpServletResponse response) throws Exception {
        assertThat(response.getStatus()).isEqualTo(200);
        Element root = DocumentBuilderFactory.newDefaultNSInstance()
                .newDocumentBuilder()
                .parse(new ByteArrayInputStream(response.getContentAsByteArray()))
                .getDocumentElement();
        assertThat(root.getLocalName()).isEqualTo("urlset");
        assertThat(root.getNamespaceURI()).isEqualTo("http://www.sitemaps.org/schemas/sitemap/0.9");
        List<Entry> entries = new ArrayList<>();
        NodeList urls = root.getElementsByTagNameNS("*", "url");
        for (int i = 0; i < urls.getLength(); i++) {
            Element url = (Element) urls.item(i);
            entries.add(new Entry(text(url, "loc"), text(url, "lastmod")));
        }
        return entries;
    }

    private static String text(Element url, String name) {
        NodeList values = url.getElementsByTagNameNS("*", name);
        return values.getLength() == 0 ? "" : values.item(0).getTextContent();
    }

    /**
     * 공개된 날 사흘과 공개되지 않은 하루. 12/2에는 대소문자를 가르면 순서가 뒤집히는 이름({@code acme/kit}, {@code Beta/tool})이
     * 순위로도 거꾸로 들어오고, 12/8에는 {@link #RETURNING}이 다시 돌아온다. 아카이브 레포는 16개라 W13이 2쪽이다.
     */
    private void publishThreeDays() {
        days.runDay(DEC_1, list(concat(BASE, List.of(RETURNING, "vercel/next.js"))));
        List<String> dec2 = concat(
                List.of("Beta/tool", "acme/kit", "zed/.github", "new/n03", "new/n02", "new/n01"), BASE.subList(0, 4));
        days.runDay(DEC_2, list(dec2));
        days.runDay(DEC_8, list(concat(dec2.subList(0, 9), List.of(RETURNING))));
        assertThat(days.introduction(DEC_8, RETURNING)).containsEntry("entry_kind", "RETURNED");
        assertThat(days.introduction(DEC_8, "acme/kit")).containsEntry("entry_kind", "STAYING");

        SnapshotRef unsent = data.successfulSnapshot(
                UNSENT_DAY,
                DailyRunStatus.SEND_MISSED,
                List.of(TrendingFixtures.item(1, UNSENT_REPO), TrendingFixtures.item(2, "base/k08")));
        fullIntro(unsent.runId(), UNSENT_REPO, 1, UNSENT_DAY);
        fullIntro(unsent.runId(), "base/k08", 2, UNSENT_DAY);
        assertThat(days.introduction(UNSENT_DAY, UNSENT_REPO)).containsEntry("entry_kind", "FIRST");
    }

    /** {@link #publishThreeDays}의 아카이브 레포: 마지막 소개일 최신순, 같은 날은 대소문자를 가르지 않는 이름순. */
    private static List<String> archiveRepos() {
        return concat(
                List.of(RETURNING),
                List.of("acme/kit", "Beta/tool", "new/n01", "new/n02", "new/n03", "zed/.github"),
                BASE,
                List.of("vercel/next.js"));
    }

    @Test
    @DisplayName("F-064: 하루 배치를 끝까지 돌리면 그날의 날짜별 상세와 새 레포가 사이트맵에 들어가고, 발송 전에는 그대로다")
    void dailyBatchAddsTheDayAndNewRepos() throws Exception {
        List<String> base = names("base", "k", 10);
        days.runDay(DEC_1, list(base));
        List<Entry> before = sitemap();
        assertThat(before)
                .containsExactlyElementsOf(Stream.concat(
                                Stream.of("/", "/archive", "/archive/dates", "/archive/" + DEC_1),
                                base.stream().map(name -> "/repos/" + name))
                        .map(path -> Entry.of(path, DEC_1))
                        .toList());

        days.prepare(list(concat(List.of("fresh/new"), base.subList(0, 9))));
        clock.set(DEC_2, LocalTime.of(5, 0));
        runner.tick();
        assertThat(days.status(DEC_2)).isEqualTo("READY");
        assertThat(sitemap()).as("메일 준비까지 끝났지만 발송 전").isEqualTo(before);

        clock.set(DEC_2, LocalTime.of(8, 0));
        runner.tick();
        clock.set(DEC_2, LocalTime.of(8, 5));
        runner.tick();
        assertThat(days.status(DEC_2)).isEqualTo("SENT");
        List<Entry> expected = new ArrayList<>(List.of(
                Entry.of("/", DEC_2),
                Entry.of("/archive", DEC_2),
                Entry.of("/archive/dates", DEC_2),
                Entry.of("/archive/" + DEC_2, DEC_2),
                Entry.of("/archive/" + DEC_1, DEC_1),
                Entry.of("/repos/fresh/new", DEC_2)));
        base.forEach(name -> expected.add(Entry.of("/repos/" + name, DEC_1)));
        assertThat(sitemap()).as("발송이 끝난 뒤").isEqualTo(expected);
    }

    @Test
    @DisplayName("F-064: 사이트맵의 모든 주소는 200이고 noindex가 없으며 canonical이 사이트맵의 주소와 글자까지 같다")
    void everyAddressOpensAndIsItsOwnCanonical() throws Exception {
        publishThreeDays();

        List<Entry> entries = sitemap();

        assertThat(entries).hasSize(3 + 3 + 16);
        SoftAssertions soft = new SoftAssertions();
        for (Entry entry : entries) {
            MockHttpServletResponse response = response(entry.path());
            Document page = Jsoup.parse(response.getContentAsString(StandardCharsets.UTF_8));
            soft.assertThat(response.getStatus()).as("%s 상태", entry.loc()).isEqualTo(200);
            soft.assertThat(page.select("meta[content*=noindex]"))
                    .as("%s noindex", entry.loc())
                    .isEmpty();
            soft.assertThat(response.getHeader("X-Robots-Tag"))
                    .as("%s X-Robots-Tag", entry.loc())
                    .isNull();
            soft.assertThat(page.select("head > link[rel=canonical]").eachAttr("href"))
                    .as("%s canonical", entry.loc())
                    .containsExactly(entry.loc());
        }
        soft.assertAll();
    }

    @Test
    @DisplayName("F-064: 사이트맵에는 공개 화면의 주소만 있고 검색·달 주소, 인증·수신 거부, 관리 페이지, 공개되지 않은 날과 레포가 없다")
    void onlyPublicAddressesAreListed() throws Exception {
        publishThreeDays();
        subscribeAndGetToken("reader@example.com");

        List<String> paths = sitemap().stream().map(Entry::path).toList();

        assertThat(paths)
                .noneMatch(path -> path.contains("?"))
                .noneMatch(path -> path.startsWith("/subscribe/"))
                .noneMatch(path -> path.startsWith("/unsubscribe"))
                .noneMatch(path -> path.startsWith("/admin"))
                .doesNotContain("/archive/" + UNSENT_DAY, "/repos/" + UNSENT_REPO)
                .containsExactlyElementsOf(concat(
                        List.of("/", "/archive", "/archive/dates"),
                        List.of("/archive/" + DEC_8, "/archive/" + DEC_2, "/archive/" + DEC_1),
                        archiveRepos().stream().map(name -> "/repos/" + name).toList()));
    }

    @Test
    @DisplayName("F-064, F-046: 사이트맵의 레포와 순서는 저장소 아카이브의 모든 쪽을 넘겨 모은 것과 같고, 같은 날은 대소문자를 가르지 않는 이름순이다")
    void reposMatchEveryPageOfTheArchive() throws Exception {
        publishThreeDays();

        List<String> listed = new ArrayList<>();
        int pages = 0;
        String next = "/archive";
        while (!next.isEmpty()) {
            assertThat(++pages).as("넘긴 쪽 수").isLessThanOrEqualTo(2);
            Document page = Jsoup.parse(open(next).html());
            listed.addAll(page.select("li.repo-row a.repo-row__link").eachAttr("href"));
            next = page.select("nav.pager a[aria-label=다음 페이지]").attr("href");
        }

        assertThat(pages).isEqualTo(2);
        assertThat(sitemap().stream()
                        .map(Entry::path)
                        .filter(path -> path.startsWith("/repos/"))
                        .toList())
                .isEqualTo(listed)
                .isEqualTo(archiveRepos().stream().map(name -> "/repos/" + name).toList());
    }

    @Test
    @DisplayName("F-064: robots.txt의 Sitemap 주소를 열면 사이트맵이다")
    void robotsPointsToTheSitemap() throws Exception {
        days.runDay(DEC_1, list(names("base", "k", 10)));

        MockHttpServletResponse robots = response("/robots.txt");

        assertThat(robots.getStatus()).isEqualTo(200);
        List<String> addresses = robots.getContentAsString(StandardCharsets.UTF_8)
                .lines()
                .filter(line -> line.startsWith("Sitemap: "))
                .map(line -> line.substring("Sitemap: ".length()))
                .toList();
        assertThat(addresses).hasSize(1);
        assertThat(addresses.getFirst()).startsWith(MailLinks.BASE_URL + "/");
        assertThat(entries(response(addresses.getFirst().substring(MailLinks.BASE_URL.length()))))
                .extracting(Entry::path)
                .contains("/", "/archive/" + DEC_1, "/repos/base/k01");
    }

    @Test
    @DisplayName("F-064: 관리 포트의 사이트맵과 robots.txt는 404다")
    void adminPortHasNeither() throws Exception {
        for (String path : List.of("/sitemap.xml", "/robots.txt")) {
            assertThat(response(path).getStatus()).as("일반 포트 %s", path).isEqualTo(200);
            assertThat(getOnAdminPort(path).getResponse().getStatus())
                    .as("관리 포트 %s", path)
                    .isEqualTo(404);
        }
    }
}
