package com.gitjoop.web.pages;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.gitjoop.core.sample.DigestSamples;
import com.gitjoop.core.view.CardKind;
import com.gitjoop.core.view.RepoCardView;
import com.gitjoop.web.WebSliceTest;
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
    void FE_008_왜_주목받나요_상자는_surface_면이고_라벨은_star_text다() throws Exception {
        assertThat(rule(".intro-reason"))
                .containsPattern("(?m)^\\s*background:\\s*var\\(--surface\\);")
                .containsPattern("(?m)^\\s*border-radius:\\s*var\\(--radius-md\\);")
                .containsPattern("(?m)^\\s*padding:[^;]*;")
                .doesNotContain("border-left");
        assertThat(rule(".intro-reason > h4")).containsPattern("(?m)^\\s*color:\\s*var\\(--star-text\\);");
        assertThat(css()).as("왼쪽 굵은 선 없음").doesNotContainPattern("border-left:\\s*([2-9]|[0-9.]+rem)");
    }

    @Test
    void 카드_안_소제목과_블록_간격_규칙이_있다() throws Exception {
        String css = css();
        assertThat(css).containsPattern("(?m)^\\.intro-easy h4,\\s*\\.intro-reason h4\\s*\\{[^}]*font-size:");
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
        RepoCardView withReason = samples.digestFull().top10().stream()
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
        assertThat(RenderedCss.declaration(css, ".rank-item__body", "border-bottom"))
                .isEqualTo("1px solid var(--border)");
        assertThat(css).doesNotContain("box-shadow");
    }

    @Test
    void FE_008_순위_세로줄과_두더지_둥근_판() throws Exception {
        assertThat(RenderedCss.declaration(css(), ".rank-item::before", "border-left"))
                .isEqualTo("1px solid var(--border)");
        assertThat(RenderedCss.declaration(css(), ".rank-chip", "background")).isEqualTo("var(--paper)");
        assertThat(RenderedCss.declaration(css(), ".rank-chip", "border-radius"))
                .isEqualTo("var(--radius-md)");
        assertThat(RenderedCss.declaration(css(), ".mascot", "background")).isEqualTo("var(--mascot-bg)");
        assertThat(RenderedCss.declaration(css(), ".mascot", "border-radius")).isEqualTo("50%");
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
