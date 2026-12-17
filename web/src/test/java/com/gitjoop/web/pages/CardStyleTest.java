package com.gitjoop.web.pages;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.gitjoop.core.sample.DigestSamples;
import com.gitjoop.core.view.CardKind;
import com.gitjoop.core.view.RepoCardView;
import com.gitjoop.web.WebSliceTest;
import com.gitjoop.web.rules.CssColorRules;
import com.gitjoop.web.rules.RenderedCss;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MockMvc;

/**
 * FE-002 카드 내부 모양 (04-ui-design.md §7.6, gitjoop-docs#66): site.css에 새 규칙으로 더한 카드 내부 스타일과
 * 템플릿이 그 클래스를 쓰는지 확인한다. FE-008부터 모양은 DESIGN.md §5.3(왜 주목받나요? 상자는 surface 면, 카드 테두리 상자 대신
 * 순위 세로줄 목록과 1px 구분선)을 따른다.
 */
@WebSliceTest
class CardStyleTest {

    @Autowired
    MockMvc mvc;

    final DigestSamples samples = new DigestSamples("https://gitjoop.test");

    @Test
    void 왜_주목받나요_상자는_surface_면이고_라벨은_1rem_본문_색이다() throws Exception {
        assertThat(rule(".intro-reason"))
                .containsPattern("(?m)^\\s*background:\\s*var\\(--surface\\);")
                .containsPattern("(?m)^\\s*border-radius:\\s*var\\(--radius-inner\\);")
                .contains("padding: var(--space-4) 1.25rem;")
                .doesNotContain("border-left");
        assertThat(rule(".intro-reason > h4")).contains("color: var(--text);", "font-size: 1rem;", "font-weight: 700;");
        assertThat(rule(".intro-reason__title"))
                .as("W10은 같은 모양의 h2")
                .contains("font-family: inherit;", "font-size: 1rem;", "font-weight: 700;");
        assertThat(css()).as("왼쪽 굵은 선 없음").doesNotContainPattern("border-left:\\s*([2-9]|[0-9.]+rem)");
    }

    @Test
    void 카드_안_소제목과_블록_간격_규칙이_있다() throws Exception {
        String css = css();
        assertThat(rule(".intro-easy p")).contains("margin: 0 0 0.875rem;", "line-height: 1.75;");
        assertThat(css)
                .containsPattern("(?m)^\\.intro-easy,\\s*\\.intro-reason,\\s*\\.intro-detail\\s*\\{[^}]*margin:");
        assertThat(rule(".card > :last-child")).contains("margin-bottom: 0;");
    }

    @Test
    void reason_블록은_인용_요소가_아닌_div이고_근거_문구를_품는다() throws Exception {
        String html = mvc.perform(
                        get(ArchivePageProbeController.PATH + "archive-detail").param("scenario", "full"))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();
        assertThat(html).doesNotContain("<blockquote");
        RepoCardView withReason = samples.digestFull().newRepos().stream()
                .filter(c -> c.kind() == CardKind.FULL && c.reason() != null && c.evidenceText() != null)
                .findFirst()
                .orElseThrow();
        String block = ArchivePagesTest.cardBlock(html, withReason.anchorId());
        Matcher reason =
                Pattern.compile("(?s)<div class=\"intro-reason\">(.*?)</div>").matcher(block);
        assertThat(reason.find()).as("intro-reason 블록").isTrue();
        assertThat(reason.group(1)).contains("왜 주목받나요?", "근거: " + withReason.evidenceText());
    }

    @Test
    void 본문_줄_높이는_1_7이고_카드는_그림자와_테두리_상자_없이_1px_구분선이다() throws Exception {
        String css = css();
        assertThat(RenderedCss.declaration(css, "body", "line-height")).isEqualTo("1.7");
        assertThat(css).doesNotContainPattern("(?m)^\\.card\\s*\\{");
        assertThat(RenderedCss.declaration(css, ".rank-item + .rank-item", "border-top"))
                .isEqualTo("var(--border-thin) solid var(--divider)");
        assertThat(CssColorRules.misplacedDecorations(css)).isEmpty();
    }

    @Test
    void 순위_세로줄은_없고_순위_표시는_알약이며_두더지_판은_어두운_화면에만_있다() throws Exception {
        assertThat(css()).doesNotContainPattern("\\.rank-item[^{,]*::before");
        assertThat(RenderedCss.declaration(css(), ".rank-chip", "background")).isEqualTo("var(--ink)");
        assertThat(RenderedCss.declaration(css(), ".rank-chip", "border-radius"))
                .isEqualTo("var(--radius-pill)");
        assertThat(RenderedCss.rule(css(), ".mascot")).doesNotContain("background", "border-radius", "overflow");
        String dark = darkBlock(css()).replaceAll("(?m)^    ", "");
        assertThat(RenderedCss.declaration(dark, ".mascot", "background")).isEqualTo("var(--mascot-bg)");
        assertThat(RenderedCss.declaration(dark, ".mascot", "border-radius")).isEqualTo("var(--radius-lg)");
        assertThat(RenderedCss.declaration(dark, ".logo-plate", "background")).isEqualTo("var(--mascot-bg)");
        assertThat(RenderedCss.declaration(dark, ".logo-plate", "border-radius"))
                .isEqualTo("var(--radius-pill)");
        assertThat(RenderedCss.declaration(dark, ".logo-plate", "padding")).isEqualTo("var(--space-1) var(--space-3)");
    }

    /** FE-029: --mascot-bg는 어두운 화면 블록 안에서만 쓰고, 동그라미(50%)·그림 자르기가 없다(DESIGN.md §5.3). */
    @Test
    void 두더지_판_배경은_어두운_화면에서만_있고_자르지_않는다() throws Exception {
        String css = css();
        String dark = darkBlock(css);
        assertThat(dark).contains("var(--mascot-bg)");
        assertThat(css.replace(dark, "")).doesNotContain("--mascot-bg");
        assertThat(css).doesNotContainPattern("border-radius\\s*:\\s*50%\\s*;");
    }

    /** {@code @media (prefers-color-scheme: dark)} 블록 하나의 안쪽 글자. 블록이 정확히 하나여야 한다(DESIGN.md §5.3). */
    static String darkBlock(String css) {
        String head = "@media (prefers-color-scheme: dark)";
        int at = css.indexOf(head);
        assertThat(at).as(head).isNotNegative();
        assertThat(css.indexOf(head, at + 1)).as(head + " 하나").isNegative();
        int open = css.indexOf('{', at);
        int depth = 0;
        for (int i = open; i < css.length(); i++) {
            if (css.charAt(i) == '{') {
                depth++;
            } else if (css.charAt(i) == '}' && --depth == 0) {
                return css.substring(open + 1, i);
            }
        }
        throw new AssertionError(head + " 블록이 닫히지 않음");
    }

    @Test
    void 숫자는_자릿수를_맞추고_AI_글은_줄바꿈을_살린다() throws Exception {
        assertThat(RenderedCss.declaration(css(), ".num", "font-variant-numeric"))
                .isEqualTo("tabular-nums");
        assertThat(RenderedCss.declaration(css(), ".num", "font-family")).isEqualTo("var(--font-mono)");
        assertThat(RenderedCss.declaration(css(), ".pre-line", "white-space")).isEqualTo("pre-line");
    }

    /** 공개 페이지가 부르는 CSS(주석 뺌, 06 §6-2). */
    String css() throws Exception {
        return RenderedCss.withoutComments(RenderedCss.publicPage(mvc));
    }

    String rule(String selector) throws Exception {
        return RenderedCss.rule(css(), selector);
    }
}
