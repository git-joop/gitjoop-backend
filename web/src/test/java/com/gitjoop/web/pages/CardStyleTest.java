package com.gitjoop.web.pages;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.gitjoop.core.view.CardKind;
import com.gitjoop.core.view.RepoCardView;
import com.gitjoop.core.view.sample.SampleViews;
import com.gitjoop.web.WebSliceTest;
import com.gitjoop.web.rules.RenderedCss;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MockMvc;

/**
 * FE-002 카드 내부 모양 (04-ui-design.md §7.6, gitjoop-docs#66): site.css에 새 규칙으로 더한 카드 내부 스타일과
 * 템플릿이 그 클래스를 쓰는지 확인한다. 강조선 색 accent의 명암비는 fragments/ThemeContrastTest가 링크 글자로 이미 잰다
 * (bg·surface 대비 4.5:1 이상이므로 글자 아닌 요소 기준 3:1도 넘는다).
 */
@WebSliceTest
class CardStyleTest {

    @Autowired
    MockMvc mvc;

    final SampleViews samples = new SampleViews("https://gitjoop.test");

    @Test
    void reason_블록에는_accent_왼쪽_강조선이_있다() throws Exception {
        assertThat(rule(".intro-reason"))
                .containsPattern("(?m)^\\s*border-left:\\s*[0-9.]+(px|rem)\\s+solid\\s+var\\(--accent\\);")
                .containsPattern("(?m)^\\s*padding:[^;]*;");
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
    void 본문_줄_높이는_1_7이고_카드는_그림자_없이_1px_테두리다() throws Exception {
        String css = css();
        assertThat(RenderedCss.declaration(css, "body", "line-height")).isEqualTo("1.7");
        assertThat(RenderedCss.declaration(css, ".card", "border")).isEqualTo("1px solid var(--border)");
        assertThat(css).doesNotContain("box-shadow");
    }

    @Test
    void 숫자는_자릿수를_맞추고_AI_글은_줄바꿈을_살린다() throws Exception {
        assertThat(RenderedCss.declaration(css(), ".num", "font-variant-numeric"))
                .isEqualTo("tabular-nums");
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
