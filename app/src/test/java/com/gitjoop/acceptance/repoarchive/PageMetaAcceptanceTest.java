package com.gitjoop.acceptance.repoarchive;

import static org.assertj.core.api.Assertions.assertThat;

import com.gitjoop.acceptance.support.MailLinks;
import com.gitjoop.core.describe.DescriptionCategory;
import com.gitjoop.core.view.PageMeta;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.List;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;

/**
 * 페이지 제목·설명과 기준 주소 인수 테스트 (BE-155): F-066, planning/02 §4.8, 02-architecture.md §6.1. 제목과 설명은 그려진 HTML로,
 * 화면에 아직 나오지 않는 {@code shareTitle}·{@code canonicalUrl}은 모델 값으로 본다.
 */
class PageMetaAcceptanceTest extends RepoArchiveAcceptanceSupport {

    private static final LocalDate FIRST_DAY = LocalDate.of(2026, 10, 31);
    private static final LocalDate SECOND_DAY = LocalDate.of(2026, 11, 20);
    private static final String LINT = "Acme/Turbo-Lint";

    private static final String HOME = "GitHub 탑10에 새로 올라온 저장소가 뭘 하는 건지, 왜 뜨는지 한국어로 풀어 매일 아침 8시에 메일로 보내 드려요.";
    private static final String ARCHIVE = "깃줍이 GitHub 탑10에서 주운 저장소를 한국어 설명과 함께 모아 뒀어요. 이름이나 하는 일로 찾아보세요.";
    private static final String DATES = "아침마다 GitHub 탑10에서 주운 저장소를 날짜별로 모아 뒀어요.";
    private static final String SUBSCRIBE = "이메일 주소만 적으면 매일 아침 8시에 새로운 저장소를 한국어로 주워다 드려요. 무료예요.";

    private record Screen(String title, String description, boolean noindex, String heading, PageMeta meta) {}

    private Screen screen(String path) throws Exception {
        MvcResult result = mvc.perform(MockMvcRequestBuilders.get(path)).andReturn();
        Document doc = Jsoup.parse(result.getResponse().getContentAsString(StandardCharsets.UTF_8));
        return new Screen(
                doc.title(),
                doc.select("head > meta[name=description]").attr("content"),
                !doc.select("head > meta[name=robots][content=noindex]").isEmpty(),
                doc.select("h1").text(),
                (PageMeta) result.getModelAndView().getModel().get("meta"));
    }

    private void expect(String path, String title, String description, String canonicalPath) throws Exception {
        Screen screen = screen(path);
        assertThat(screen.title()).as(path).isEqualTo(title);
        assertThat(screen.description()).as(path).isEqualTo(description);
        assertThat(screen.meta().canonicalUrl())
                .as(path)
                .isEqualTo(canonicalPath == null ? null : MailLinks.BASE_URL + canonicalPath);
        assertThat(screen.meta().shareTitle())
                .as(path)
                .isEqualTo(path.equals("/") ? title : title.substring(0, title.length() - " · 깃줍".length()));
    }

    private void twoDays() {
        publishDay(FIRST_DAY, LINT);
        publishDay(SECOND_DAY, LINT, "docs/writer");
    }

    @Test
    void F066_공개_화면의_제목과_설명과_기준_주소가_표와_같다() throws Exception {
        twoDays();

        expect("/", "깃줍 - GitHub 트렌딩을 매일 아침 한국어 메일로", HOME, "/");
        expect("/subscribe", "구독하기 · 깃줍", SUBSCRIBE, "/subscribe");
        expect("/archive", "한국어로 읽는 GitHub 저장소 모음 · 깃줍", ARCHIVE, "/archive");
        expect("/archive/dates", "날짜별 GitHub 트렌딩 소개 · 깃줍", DATES, "/archive/dates");
        expect(
                "/archive/dates?month=2026-10&utm_source=x",
                "2026년 10월 GitHub 트렌딩 소개 · 깃줍",
                DATES,
                "/archive/dates?month=2026-10");
        expect("/privacy?utm_source=x", "개인정보 처리방침 · 깃줍", HOME, "/privacy");
        assertThat(List.of(HOME, SUBSCRIBE, ARCHIVE, DATES)).doesNotHaveDuplicates();
    }

    @Test
    void F066_날짜별_상세의_설명은_그날_메일의_미리보기_문구다() throws Exception {
        twoDays();

        expect(
                "/archive/2026-11-20?utm_source=x",
                "2026년 11월 20일 GitHub 트렌딩 · 깃줍",
                LINT + " hook " + SECOND_DAY,
                "/archive/2026-11-20");
    }

    @Test
    void F066_레포_상세의_제목은_화면의_큰_제목을_담고_기준_주소는_DB에_있는_이름이다() throws Exception {
        twoDays();
        String title = LINT + " - " + LINT + " hook " + SECOND_DAY + " · 깃줍";
        String description = LINT + " 한 줄 소개 " + SECOND_DAY;

        expect("/repos/" + LINT, title, description, "/repos/" + LINT);
        expect("/repos/acme/TURBO-lint?utm_source=x", title, description, "/repos/" + LINT);
        assertThat(screen("/repos/" + LINT).heading()).isEqualTo(LINT + " hook " + SECOND_DAY);
    }

    @Test
    void F066_date로_다른_날을_보면_그날의_큰_제목이고_기준_주소가_없다() throws Exception {
        twoDays();

        String path = "/repos/" + LINT + "?date=" + FIRST_DAY;
        expect(path, LINT + " - " + LINT + " hook " + FIRST_DAY + " · 깃줍", LINT + " 한 줄 소개 " + SECOND_DAY, null);
        assertThat(screen(path).heading()).isEqualTo(LINT + " hook " + FIRST_DAY);
        assertThat(screen(path).noindex()).isTrue();
    }

    @Test
    void F066_긴_큰_제목을_자르지_않고_큰_제목이_없으면_이름만_쓴다() throws Exception {
        twoDays();
        String hook = "아주 긴 제목 ".repeat(30).strip();
        jdbc.update("update introduction set hook = ?", hook);

        assertThat(screen("/repos/" + LINT).title()).isEqualTo(LINT + " - " + hook + " · 깃줍");

        jdbc.update("update introduction set hook = null, one_liner = null");
        expect("/repos/" + LINT, LINT + " · 깃줍", HOME, "/repos/" + LINT);
        assertThat(screen("/repos/" + LINT).heading()).isEqualTo(LINT);
    }

    @Test
    void 레포_아카이브의_기준_주소는_거르지_않은_쪽만_자기_주소다() throws Exception {
        String[] names = new String[16];
        for (int i = 0; i < names.length; i++) {
            names[i] = String.format("list/repo%02d", i + 1);
            givenDescription(names[i], Description.of("글을 정리하는 도구 " + i, DescriptionCategory.DOCS));
        }
        publishDay(SECOND_DAY, names);
        assertThat(describeJob(SECOND_DAY).run()).isPresent();
        jdbc.update("update repository set language = 'Go'");

        assertThat(canonical("/archive")).isEqualTo("/archive");
        assertThat(canonical("/archive?page=1")).isEqualTo("/archive");
        assertThat(canonical("/archive?page=2")).isEqualTo("/archive?page=2");
        assertThat(canonical("/archive?page=99")).isEqualTo("/archive?page=2");
        assertThat(canonical("/archive?page=2&sort=recent&utm_source=x")).isEqualTo("/archive?page=2");
        assertThat(canonical("/archive?utm_source=x")).isEqualTo("/archive");
        for (String path : List.of(
                "/archive?cat=docs&page=2", "/archive?sort=stars", "/archive?sort=stars&page=2", "/archive?lang=Go")) {
            assertThat(canonical(path)).as(path).isEqualTo("/archive");
            assertThat(screen(path).noindex()).as(path).isFalse();
        }
        assertThat(open("/archive?lang=Go&page=2").rowNames()).hasSize(1);
        assertThat(canonical("/archive?lang=Go&page=2")).isEqualTo("/archive");
    }

    private String canonical(String path) throws Exception {
        String url = screen(path).meta().canonicalUrl();
        assertThat(url).as(path).startsWith(MailLinks.BASE_URL);
        return url.substring(MailLinks.BASE_URL.length());
    }

    @Test
    void noindex인_화면과_404는_기준_주소가_없다() throws Exception {
        twoDays();

        for (String path : List.of(
                "/archive?q=writer&page=2",
                "/archive/dates?month=2026-08",
                "/repos/" + LINT + "?date=abc",
                "/subscribe/sent",
                "/subscribe/verify?token=test-token",
                "/unsubscribe?token=test-token",
                "/unsubscribe/done")) {
            Screen screen = screen(path);
            assertThat(screen.noindex()).as(path).isTrue();
            assertThat(screen.meta().canonicalUrl()).as(path).isNull();
        }
        for (String path : List.of("/archive/2026-11-19", "/repos/nobody/nothing")) {
            Screen screen = screen(path);
            assertThat(screen.title()).as(path).isEqualTo("주울 게 없는 곳이에요 · 깃줍");
            assertThat(screen.description()).as(path).isEqualTo(HOME);
            assertThat(screen.noindex()).as(path).isFalse();
            assertThat(screen.meta().canonicalUrl()).as(path).isNull();
        }
    }
}
