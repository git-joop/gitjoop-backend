package com.gitjoop.web.pages;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.gitjoop.web.WebSliceTest;
import com.gitjoop.web.rules.CssColorRules;
import com.gitjoop.web.rules.RenderedCss;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MockMvc;

/**
 * FE-031 수용 기준: 화면 정렬(DESIGN.md §3.1·§5.3·§6.1, 03 §3). 폭 하나(.wrap), 한국어 줄바꿈, 가운데 폼의 동의 줄,
 * 그림 옆 글의 같은 왼쪽 끝, 숫자 글꼴, 360px 머리, 첫 화면 장면. 실제 좌표는 PR 본문의 헤드리스 브라우저 측정값으로 본다.
 */
@WebSliceTest
class ScreenAlignmentTest {

    /** 본문 폭을 좁혀도 되는 규칙(DESIGN §6.1): 감싸개 자신, W10 레포 이미지와 큰 제목(최대 48rem), W8·W11 본문(최대 50rem), 글이 짧은 화면의 글(28rem)과 W2·W14 폼(30rem). */
    static final Set<String> NARROWING_ALLOWED = Set.of(
            ".wrap",
            ".repo-image",
            ".burrow-head .repo-head__title",
            ".list-column",
            ".hill__text",
            ".burrow--hill .contact-form, .burrow--hill .subscribe-form");

    static final Pattern RULE = Pattern.compile("([^{}]+)\\{([^{}]*)}");
    static final Pattern MAX_WIDTH = Pattern.compile("(?:^|[;\\s])max-width\\s*:\\s*([^;]+);");

    @Autowired
    MockMvc mvc;

    String css() throws Exception {
        return RenderedCss.withoutComments(RenderedCss.publicPage(mvc));
    }

    Document render(String page, String scenario) throws Exception {
        return Jsoup.parse(
                mvc.perform(get(ArchivePageProbeController.PATH + page).param("scenario", scenario))
                        .andExpect(status().isOk())
                        .andReturn()
                        .getResponse()
                        .getContentAsString(StandardCharsets.UTF_8));
    }

    /** 미디어 쿼리 안을 포함해 {@code max-width}로 폭을 좁히는(100%·none이 아닌) 규칙 가운데 허용 목록 밖의 선택자. */
    static List<String> narrowingOutsideWrap(String css) {
        List<String> found = new ArrayList<>();
        Matcher rule = RULE.matcher(css);
        while (rule.find()) {
            Matcher mw = MAX_WIDTH.matcher(rule.group(2));
            if (!mw.find()) {
                continue;
            }
            String value = mw.group(1).trim();
            String selector = rule.group(1).trim().replaceAll("\\s+", " ");
            if (!value.equals("100%") && !value.equals("none") && !NARROWING_ALLOWED.contains(selector)) {
                found.add(selector + " { max-width: " + value + " }");
            }
        }
        return found;
    }

    @Test
    void 폭은_wrap_하나이고_gutter는_좁은_화면_16px_넓은_화면_24px이다() throws Exception {
        String css = css();
        assertThat(RenderedCss.rule(css, ".wrap"))
                .contains("box-sizing: content-box;")
                .contains("max-width: var(--reading-width);")
                .contains("margin-inline: auto;")
                .contains("padding-inline: var(--gutter);");
        assertThat(RenderedCss.rootVariables(css)).containsEntry("--gutter", "16px");
        assertThat(css).containsPattern("(?s)@media \\(min-width: 40em\\) \\{\\s*:root \\{\\s*--gutter: 24px;");
        assertThat(css).doesNotContain(".container");
    }

    @Test
    void wrap_밖에_본문_폭을_좁히는_max_width가_없다() throws Exception {
        assertThat(narrowingOutsideWrap(css())).isEmpty();
    }

    @Test
    void 본문_폭을_좁히는_규칙이_있으면_찾아낸다() {
        String bad = """
                .mail-frame {
                    max-width: 36rem;
                }
                @media (min-width: 40em) {
                    .page {
                        max-width: 60rem;
                    }
                }
                .repo-head__topic {
                    max-width: 100%;
                }
                """;

        assertThat(narrowingOutsideWrap(bad))
                .containsExactly(".mail-frame { max-width: 36rem }", ".page { max-width: 60rem }");
    }

    @Test
    void 머리_꼬리_본문이_같은_wrap_안에_있다() throws Exception {
        for (String page : List.of("home", "archive-detail", "repo")) {
            Document doc = render(
                    page,
                    switch (page) {
                        case "home" -> "latest";
                        case "repo" -> "repo";
                        default -> "full";
                    });
            assertThat(doc.select("header.site-header > .wrap.site-header__inner"))
                    .as(page)
                    .hasSize(1);
            assertThat(doc.select("footer.site-footer > .wrap")).as(page).hasSize(1);
            assertThat(doc.select("main .wrap")).as(page).isNotEmpty();
            assertThat(doc.select(".container")).as(page).isEmpty();
        }
        for (Element section : render("home", "latest").select("main > section")) {
            assertThat(section.select("> .wrap")).as(section.className()).hasSize(1);
        }
    }

    @Test
    void 한국어는_단어_중간에서_줄을_바꾸지_않고_링크는_한_덩어리다() throws Exception {
        String css = css();
        assertThat(RenderedCss.rule(css, "body"))
                .contains("word-break: keep-all;")
                .contains("overflow-wrap: break-word;")
                .doesNotContain("anywhere");
        assertThat(RenderedCss.declaration(css, ".field__privacy-link", "white-space"))
                .isEqualTo("nowrap");
        assertThat(RenderedCss.declaration(css, ".site-footer__links a", "white-space"))
                .isEqualTo("nowrap");
        assertThat(RenderedCss.declaration(css, ".site-nav__link", "white-space"))
                .isEqualTo("nowrap");
        for (String selector :
                List.of(".card__name", ".repo-row__name", ".burrow-head .repo-head__title", ".similar-list__link")) {
            assertThat(RenderedCss.declaration(css, selector, "overflow-wrap"))
                    .as(selector)
                    .isEqualTo("anywhere");
        }
        for (Element form : render("home", "latest").select("main form")) {
            assertThat(form.select("a.field__privacy-link[href=/privacy]")).hasSize(1);
        }
    }

    @Test
    void 스타_수와_개수는_본문_글꼴에_tabular_nums이고_땅굴_화면의_순위_숫자도_본문_글꼴이다() throws Exception {
        String css = css();
        for (String selector : List.of(".repo-row__stars", ".chip__count", ".info-list dd", ".tnum")) {
            assertThat(RenderedCss.rule(css, selector)).as(selector).doesNotContain("font-family");
            assertThat(RenderedCss.declaration(css, selector, "font-variant-numeric"))
                    .as(selector)
                    .isEqualTo("tabular-nums");
        }
        assertThat(RenderedCss.rule(css, ".archive-results__count"))
                .as("W13 결과 수는 card-h2")
                .contains("font-family: var(--font-display);", "font-variant-numeric: tabular-nums;");
        Document repo = render("repo", "repo");
        assertThat(repo.select("dl.info-list .num")).isEmpty();
        Element chip = render("archive-detail", "full").selectFirst(".rank-chip__num");
        assertThat(chip).isNotNull();
        assertThat(chip.hasClass("num")).isTrue();
        assertThat(RenderedCss.declaration(css, ".num", "font-family")).isEqualTo("var(--font-mono)");
        assertThat(RenderedCss.declaration(css, ".burrow .num", "font-family")).isEqualTo("inherit");
    }

    @Test
    void 좁은_화면_머리는_한_줄이고_링크는_짧은_글자로_모두_보인다() throws Exception {
        String css = css();
        assertThat(RenderedCss.declaration(css, ".site-nav__wide", "display")).isEqualTo("none");
        assertThat(css)
                .containsPattern("(?s)@media \\(min-width: 40em\\) \\{[^@]*\\.site-nav__wide \\{\\s*display: inline;");
        assertThat(css).doesNotContain("site-nav__link--dates");
        for (String selector :
                List.of(".site-nav", ".site-nav__links", ".site-nav__link", ".site-nav .button--small")) {
            assertThat(RenderedCss.rule(css, selector)).as(selector).doesNotContain("display: none");
        }
        assertThat(RenderedCss.declaration(css, ".site-nav", "flex-wrap")).isEqualTo("nowrap");
        assertThat(RenderedCss.declaration(css, ".site-nav__links", "gap")).isEqualTo("var(--space-3)");
        assertThat(RenderedCss.declaration(css, ".site-nav__link", "font-size")).isEqualTo("0.875rem");
        assertThat(RenderedCss.declaration(css, ".site-nav__link", "line-height"))
                .as("누를 높이")
                .isEqualTo("2.75rem");
        assertThat(RenderedCss.declaration(css, ".site-nav .button--small", "padding"))
                .isEqualTo("var(--space-1) var(--space-3)");
        assertThat(RenderedCss.declaration(css, ".logo", "flex")).isEqualTo("none");
        Document home = render("home", "latest");
        assertThat(home.select("header nav a"))
                .extracting(a -> a.text() + " " + a.attr("href"))
                .containsExactly("날짜별 소개 /archive/dates", "저장소 아카이브 /archive", "구독하기 /subscribe");
        home.select(".site-nav__wide").remove();
        assertThat(home.select("header nav a").eachText()).containsExactly("날짜별", "아카이브", "구독");
    }

    @Test
    void 첫_화면_동의_줄은_왼쪽_정렬이고_체크_상자와_처리방침_링크가_한_줄_흐름이다() throws Exception {
        String css = css();
        assertThat(RenderedCss.rule(css, ".burrow--home .field--consent"))
                .contains("display: flex;", "flex-wrap: wrap;", "align-items: center;")
                .as("줄이 바뀌면 동의 줄과 링크 사이 8px")
                .contains("gap: var(--space-2) var(--space-3);")
                .doesNotContain("justify-content", "text-align");
        for (Element form : render("home", "latest").select("main form")) {
            Element consent = form.selectFirst(".field--consent");
            assertThat(consent).isNotNull();
            assertThat(consent.select("input[type=checkbox]")).hasSize(1);
            assertThat(consent.select("a[href=/privacy]")).hasSize(1);
        }
    }

    @Test
    void 첫_화면_장면은_64px_올라가되_누르기를_막지_않고_그림자와_그라데이션은_정한_곳에만_있다() throws Exception {
        String css = css();
        assertThat(RenderedCss.rule(css, ".home-hero .scene--burrow"))
                .contains("margin-top: -64px;", "pointer-events: none;", "z-index: -1;");
        assertThat(RenderedCss.rule(css, ".scene__img")).contains("display: block;", "width: 100%;");
        assertThat(CssColorRules.misplacedDecorations(css)).isEmpty();
    }
}
