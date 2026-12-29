package com.gitjoop.acceptance.web;

import static com.gitjoop.acceptance.support.MultiDayRunner.concat;
import static com.gitjoop.acceptance.support.MultiDayRunner.hookOf;
import static com.gitjoop.acceptance.support.MultiDayRunner.list;
import static com.gitjoop.acceptance.support.MultiDayRunner.names;
import static com.gitjoop.acceptance.support.MultiDayRunner.preheader;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

import com.gitjoop.acceptance.support.MailLinks;
import com.gitjoop.acceptance.support.MultiDayRunner;
import com.gitjoop.batch.schedule.DailyBatchRunner;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.time.LocalDate;
import java.util.List;
import javax.imageio.ImageIO;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.mock.web.MockHttpServletResponse;

/**
 * TE-047: 페이지 제목·설명과 링크 미리 보기를 실제 하루 배치로 만든 DB와 앱 전체로 본다 (F-065, F-066, DEC-64,
 * planning/02 §4.8, 02-architecture.md §6.1·§6.8).
 *
 * <p>이스케이프, 값이 없을 때의 기본값, 기준 주소의 경계값은 web 테스트와 {@code PageMetaAcceptanceTest}가 본다.
 */
class SharePreviewAcceptanceTest extends WebAcceptanceSupport {

    private static final LocalDate NOV_30 = LocalDate.of(2026, 11, 30);
    private static final LocalDate DEC_1 = LocalDate.of(2026, 12, 1);
    private static final String REPO = "share/alpha";
    private static final String REPO_SUMMARY = "링크 카드를 시험하려고 한 문장으로 적은 저장소 설명이에요.";

    private static final String TITLE_TAIL = " · 깃줍";
    private static final String HOME_TITLE = "깃줍 - GitHub 트렌딩을 매일 아침 한국어 메일로";
    private static final String HOME_DESCRIPTION =
            "GitHub 탑10에 새로 올라온 저장소가 뭘 하는 건지, 왜 뜨는지 한국어로 풀어 매일 아침 8시에 메일로 보내 드려요.";
    private static final String ARCHIVE_DESCRIPTION = "깃줍이 GitHub 탑10에서 주운 저장소를 한국어 설명과 함께 모아 뒀어요. 이름이나 하는 일로 찾아보세요.";
    private static final String DATES_DESCRIPTION = "아침마다 GitHub 탑10에서 주운 저장소를 날짜별로 모아 뒀어요.";
    private static final String SUBSCRIBE_DESCRIPTION = "이메일 주소만 적으면 매일 아침 8시에 새로운 저장소를 한국어로 주워다 드려요. 무료예요.";

    /** 화면 하나와 planning/02 §4.8이 정한 제목·설명. {@code shareTitle}은 카드 제목이다. */
    private record Screen(String path, String title, String shareTitle, String description) {

        static Screen of(String path, String shareTitle, String description) {
            return new Screen(path, shareTitle + TITLE_TAIL, shareTitle, description);
        }
    }

    @Autowired
    private DailyBatchRunner runner;

    private MultiDayRunner days;

    @BeforeEach
    void twoDays() {
        days = new MultiDayRunner(clock, trending, github, llm, mailSender, runner, jdbc);
        List<String> base = names("base", "k", 10);
        days.runDay(NOV_30, list(base));
        days.runDay(DEC_1, list(concat(List.of(REPO), base.subList(0, 9))));
        assertThat(jdbc.update("""
                insert into repo_description (repo_id, kind, description_date, summary, features, category,
                                              what, how, who, source_snapshot_id, is_current, created_at)
                select s.repo_id, 'NEW', d.run_date, ?, '["기능"]', 'DEV_TOOLS',
                       '["무엇"]', '{"paragraphs":["어떻게"],"flow":null}', '["누구"]', s.id, true, now()
                from repo_detail_snapshot s
                join daily_run d on d.id = s.run_id
                join repository r on r.id = s.repo_id
                where r.full_name = ? and d.run_date = ?
                """, REPO_SUMMARY, REPO, DEC_1)).as("레포 설명 1개").isEqualTo(1);
    }

    private List<Screen> screens() {
        String preheader = preheader(days.mailOn(DEC_1).html());
        assertThat(preheader).as("12/1 메일의 미리보기 문구").contains(hookOf(REPO));
        return List.of(
                new Screen("/", HOME_TITLE, HOME_TITLE, HOME_DESCRIPTION),
                Screen.of("/archive", "한국어로 읽는 GitHub 저장소 모음", ARCHIVE_DESCRIPTION),
                Screen.of("/archive/dates", "날짜별 GitHub 트렌딩 소개", DATES_DESCRIPTION),
                Screen.of("/archive/dates?month=2026-11", "2026년 11월 GitHub 트렌딩 소개", DATES_DESCRIPTION),
                Screen.of("/archive/" + DEC_1, "2026년 12월 1일 GitHub 트렌딩", preheader),
                Screen.of("/repos/" + REPO, REPO + " - " + hookOf(REPO), REPO_SUMMARY),
                Screen.of("/subscribe", "구독하기", SUBSCRIBE_DESCRIPTION));
    }

    private Document document(String path) throws Exception {
        Page page = open(path);
        assertThat(page.status()).as(path).isEqualTo(200);
        return Jsoup.parse(page.html());
    }

    private static List<String> property(Document page, String name) {
        return page.select("head > meta[property=" + name + "]").eachAttr("content");
    }

    private static void assertTitleAndDescription(Document page, Screen screen) {
        assertThat(page.select("head > title").eachText()).as(screen.path()).containsExactly(screen.title());
        assertThat(page.select("head > meta[name=description]").eachAttr("content"))
                .as(screen.path())
                .containsExactly(screen.description());
    }

    private void assertCard(Document page, Screen screen) throws Exception {
        assertThat(property(page, "og:title")).as(screen.path()).containsExactly(screen.shareTitle());
        assertThat(property(page, "og:description")).as(screen.path()).containsExactly(screen.description());
        List<String> images = property(page, "og:image");
        assertThat(images).as(screen.path()).hasSize(1);
        assertThat(images.getFirst()).as(screen.path()).startsWith(MailLinks.BASE_URL + "/");

        MockHttpServletResponse image = mvc.perform(get(images.getFirst().substring(MailLinks.BASE_URL.length())))
                .andReturn()
                .getResponse();
        assertThat(image.getStatus()).as(images.getFirst()).isEqualTo(200);
        assertThat(image.getContentType()).as(images.getFirst()).isEqualTo("image/png");
        BufferedImage png = ImageIO.read(new ByteArrayInputStream(image.getContentAsByteArray()));
        assertThat(List.of(png.getWidth(), png.getHeight()))
                .as(images.getFirst())
                .containsExactly(1200, 630);
    }

    @Test
    @DisplayName("F-066: 공개 화면 일곱 곳의 제목과 설명이 planning/02 §4.8의 표와 같다")
    void titlesAndDescriptionsMatchThePlan() throws Exception {
        for (Screen screen : screens()) {
            assertTitleAndDescription(document(screen.path()), screen);
        }
    }

    @Test
    @DisplayName("F-065: 카드 제목은 페이지 제목에서 맨 뒤 ' · 깃줍'을 뺀 것이고, 설명은 페이지 설명과 같고, 그림을 열면 PNG다")
    void cardsRepeatTitleAndDescriptionWithAnImage() throws Exception {
        for (Screen screen : screens()) {
            Document page = document(screen.path());

            assertCard(page, screen);
            assertThat(property(page, "og:url")).as(screen.path()).containsExactly(MailLinks.BASE_URL + screen.path());
        }
    }

    @Test
    @DisplayName("F-065: 메일의 레포 상세 링크를 열어도 카드의 제목·설명·그림이 있고 og:url은 없다")
    void mailLinkHasACardWithoutAddress() throws Exception {
        List<String> links = Jsoup.parse(days.mailOn(DEC_1).html())
                .select("a[href^=" + MailLinks.BASE_URL + "/repos/" + REPO + "?]")
                .eachAttr("href")
                .stream()
                .distinct()
                .toList();
        assertThat(links).containsExactly(MailLinks.BASE_URL + "/repos/" + REPO + "?date=" + DEC_1);
        String path = links.getFirst().substring(MailLinks.BASE_URL.length());

        Document page = document(path);

        Screen screen = Screen.of(path, REPO + " - " + hookOf(REPO), REPO_SUMMARY);
        assertTitleAndDescription(page, screen);
        assertCard(page, screen);
        assertThat(property(page, "og:url")).isEmpty();
        assertThat(page.select("link[rel=canonical]")).isEmpty();
    }
}
