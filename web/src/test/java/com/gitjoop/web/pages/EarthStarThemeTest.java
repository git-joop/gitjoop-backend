package com.gitjoop.web.pages;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.gitjoop.web.WebSliceTest;
import com.gitjoop.web.rules.RenderedCss;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MockMvc;

/**
 * FE-030 흙과 별 테마 (DEC-31, DESIGN.md §4·§5.3·§7): 모서리·선 두께 변수, 그림자·그라데이션 없음, 선 두께는 변수로만, 알약 모양 부품.
 */
@WebSliceTest
class EarthStarThemeTest {

    /** {@code border}·{@code border-top} 등과 {@code border-width} 선언 값에 px 두께 글자가 있는 것. */
    static final Pattern LITERAL_BORDER_WIDTH = Pattern.compile(
            "(?m)(?:^|[;{\\s])(border(?:-(?:top|right|bottom|left))?(?:-width)?)\\s*:\\s*([^;}]*\\b\\d+(?:\\.\\d+)?px[^;}]*)");

    @Autowired
    MockMvc mvc;

    @Test
    void base_css_root에_모서리와_선_두께_변수가_YAML_값이고_grid_size가_없다() throws Exception {
        String css = RenderedCss.publicPage(mvc);
        assertThat(RenderedCss.rootVariables(css))
                .containsEntry("--radius-sm", "4px")
                .containsEntry("--radius-md", "12px")
                .containsEntry("--radius-lg", "18px")
                .containsEntry("--radius-pill", "999px")
                .containsEntry("--radius-mark", "2px")
                .containsEntry("--border-thick", "2px")
                .containsEntry("--border-thin", "1px")
                .doesNotContainKey("--grid-size");
    }

    @Test
    void site_css에_그라데이션_그림자_grid가_없고_선_두께는_변수만_쓴다() throws Exception {
        String site = RenderedCss.withoutComments(asset("/site.css"));
        assertThat(site).doesNotContain("linear-gradient", "radial-gradient", "box-shadow", "--grid");
        assertThat(literalBorderWidths(site)).isEmpty();
        assertThat(literalBorderWidths(RenderedCss.withoutComments(asset("/base.css"))))
                .isEmpty();
    }

    @Test
    void 선_두께_검사는_px_글자를_쓴_border를_잡고_변수와_0은_통과시킨다() {
        assertThat(literalBorderWidths(".a {\n    border: 1px solid var(--border);\n}"))
                .containsExactly("border: 1px solid var(--border)");
        assertThat(literalBorderWidths(".a { border-top-width: 2px; }")).containsExactly("border-top-width: 2px");
        assertThat(literalBorderWidths(".a {\n    border: var(--border-thin) solid var(--border);\n    border: 0;\n}"))
                .isEmpty();
        assertThat(literalBorderWidths(".a { border-radius: 2px; }")).isEmpty();
    }

    @Test
    void 렌더링한_W1과_W9의_주_버튼_순위_칩_글자_태그와_W13_분류_칩은_알약이다() throws Exception {
        String css = RenderedCss.publicPage(mvc);
        Document home = render("home", "latest");
        Document day = render("archive-detail", "full");

        Set<String> classes = new LinkedHashSet<>();
        classes.addAll(firstClasses(home, ".button"));
        classes.addAll(firstClasses(home, ".rank-chip"));
        classes.addAll(firstClasses(day, ".rank-chip"));
        classes.addAll(firstClasses(day, ".tag"));
        assertThat(classes).as("렌더링한 W1·W9의 부품 클래스").contains("button", "rank-chip", "tag");
        for (String cls : List.of("button", "rank-chip", "tag", "chip")) {
            assertThat(RenderedCss.declaration(css, "." + cls, "border-radius"))
                    .as(".%s 모서리", cls)
                    .isEqualTo("var(--radius-pill)");
        }
        assertThat(RenderedCss.declaration(css, ".pager__item", "border-radius"))
                .isEqualTo("var(--radius-pill)");
    }

    @Test
    void 부품의_색과_선_두께가_DESIGN_5_3_표와_같다() throws Exception {
        String css = RenderedCss.withoutComments(RenderedCss.publicPage(mvc));
        String thick = "var(--border-thick) solid var(--border)";
        String thin = "var(--border-thin) solid var(--border)";
        String divider = "var(--border-thin) solid var(--divider)";

        assertThat(RenderedCss.declaration(css, ".button", "background")).isEqualTo("var(--accent)");
        assertThat(RenderedCss.declaration(css, ".button", "border")).isEqualTo("0");
        assertThat(RenderedCss.declaration(css, ".button--neutral", "background"))
                .isEqualTo("var(--paper)");
        assertThat(RenderedCss.declaration(css, ".button--neutral", "border")).isEqualTo(thick);
        assertThat(RenderedCss.declaration(css, ".field__input", "border")).isEqualTo(thick);
        assertThat(RenderedCss.declaration(css, ".rank-chip", "border")).isEqualTo(thick);
        assertThat(RenderedCss.declaration(css, ".rank-chip", "color")).isEqualTo("var(--text)");
        assertThat(RenderedCss.rule(css, ".rank-chip--lead"))
                .contains("background: var(--star);", "color: var(--on-star);")
                .doesNotContain("border");
        assertThat(RenderedCss.declaration(css, ".tag", "background")).isEqualTo("var(--tag)");
        assertThat(RenderedCss.declaration(css, ".tag", "color")).isEqualTo("var(--on-tag)");
        assertThat(RenderedCss.declaration(css, ".tag", "font-size")).isEqualTo("0.75rem");
        assertThat(RenderedCss.declaration(css, ".tag", "font-weight")).isEqualTo("700");
        assertThat(RenderedCss.declaration(css, ".mail-frame", "border")).isEqualTo(thick);
        assertThat(RenderedCss.declaration(css, ".detail-body", "border")).isEqualTo(thick);
        assertThat(RenderedCss.declaration(css, ".repo-latest .detail-body", "border-width"))
                .isEqualTo("var(--border-thin)");
        assertThat(RenderedCss.declaration(css, ".detail-flow__num", "border")).isEqualTo(thick);
        assertThat(RenderedCss.declaration(css, ".home-cta", "border-radius")).isEqualTo("var(--radius-lg)");

        assertThat(RenderedCss.declaration(css, ".site-header", "border-bottom"))
                .isEqualTo(divider);
        assertThat(RenderedCss.declaration(css, ".site-footer", "border-top")).isEqualTo(divider);
        assertThat(RenderedCss.declaration(css, ".rank-item::before", "border-left"))
                .isEqualTo(thin);
        assertThat(css).containsPattern("(?m)^code \\{[^}]*background: var\\(--surface\\);");
        assertThat(css).doesNotContainPattern("(?m)^code \\{[^}]*border(-color|-width|-style)?:");
        assertThat(RenderedCss.declaration(css, ".archive-search__select", "border"))
                .isEqualTo(thin);
        assertThat(RenderedCss.declaration(css, ".chip", "border")).isEqualTo(thin);
        assertThat(RenderedCss.declaration(css, ".repo-image", "border")).isEqualTo(divider);

        assertThat(RenderedCss.rule(css, ".site-nav__link[aria-current=\"page\"]"))
                .contains("text-decoration-color: var(--star);", "text-decoration-thickness: 3px;");
    }

    /** FE-034 (DEC-43, DESIGN.md §4): 글을 나누는 선은 모두 1px divider다. */
    @ParameterizedTest(name = "{0}")
    @CsvSource(
            delimiter = '|',
            value = {
                ".site-header|border-bottom",
                ".site-footer|border-top",
                ".rank-item__body|border-bottom",
                ".row|border-bottom",
                ".steps__item|border-bottom",
                ".faq__item|border-bottom",
                ".mail-frame__item + .mail-frame__item|border-top",
                ".mail-frame__more|border-top",
                ".repo-list|border-top",
                ".repo-row|border-bottom",
                ".info-list|border-top",
                ".info-list__row|border-bottom",
                ".change-list|border-top",
                ".change-list__row|border-bottom",
                ".intro-log|border-top",
                ".intro-log__row|border-bottom",
                ".repo-image|border"
            })
    void 글을_나누는_선은_1px_divider다(String selector, String property) throws Exception {
        assertThat(RenderedCss.declaration(RenderedCss.publicPage(mvc), selector, property))
                .isEqualTo("var(--border-thin) solid var(--divider)");
    }

    /** FE-034 (DEC-19): 공통 head의 라이트·다크 :root에 divider 토큰이 나온다. */
    @Test
    void root에_divider가_라이트와_다크_모두_있다() throws Exception {
        String html = mvc.perform(get("/privacy"))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString(StandardCharsets.UTF_8);
        int dark = html.indexOf("prefers-color-scheme: dark");
        assertThat(dark).isPositive();
        assertThat(html.substring(0, dark)).contains("--divider: #e2cdb7;").doesNotContain("--divider: #453428;");
        assertThat(html.substring(dark)).contains("--divider: #453428;");
    }

    /** FE-034 (DESIGN.md §3.4): 구역 제목은 h2 기본 모양(Jua 1.375rem text)이고 따로 글꼴·크기·색을 주지 않는다. */
    @Test
    void 구역_제목은_h2_기본_모양이다() throws Exception {
        String css = RenderedCss.publicPage(mvc);
        assertThat(RenderedCss.rule(css, ".section__title")).doesNotContain("color", "font", "line-height", "letter");
        assertThat(css)
                .containsPattern("(?m)^h1,\\s*h2 \\{[^}]*font-family: var\\(--font-display\\);")
                .containsPattern("(?m)^h2 \\{[^}]*font-size: 1\\.375rem;");
    }

    static List<String> literalBorderWidths(String css) {
        List<String> found = new ArrayList<>();
        Matcher m = LITERAL_BORDER_WIDTH.matcher(css);
        while (m.find()) {
            found.add(m.group(1) + ": " + m.group(2).trim());
        }
        return found;
    }

    private static Set<String> firstClasses(Document doc, String selector) {
        Element el = doc.selectFirst(selector);
        assertThat(el).as(selector).isNotNull();
        return el.classNames();
    }

    private Document render(String page, String scenario) throws Exception {
        return Jsoup.parse(
                mvc.perform(get(ArchivePageProbeController.PATH + page).param("scenario", scenario))
                        .andExpect(status().isOk())
                        .andReturn()
                        .getResponse()
                        .getContentAsString(StandardCharsets.UTF_8));
    }

    private String asset(String path) throws Exception {
        return mvc.perform(get(path))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString(StandardCharsets.UTF_8);
    }
}
