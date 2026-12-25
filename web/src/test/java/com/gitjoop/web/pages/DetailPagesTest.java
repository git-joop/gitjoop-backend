package com.gitjoop.web.pages;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.gitjoop.core.sample.DigestSamples;
import com.gitjoop.core.sample.RepoPageSamples;
import com.gitjoop.core.view.DetailBlockView;
import com.gitjoop.core.view.DetailColumnView;
import com.gitjoop.core.view.DetailColumnsView;
import com.gitjoop.core.view.DetailSectionView;
import com.gitjoop.core.view.DetailView;
import com.gitjoop.core.view.FlowStepView;
import com.gitjoop.core.view.InlineSpan;
import com.gitjoop.core.view.ParagraphView;
import com.gitjoop.web.WebSliceTest;
import com.gitjoop.web.rules.RenderedCss;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.jsoup.select.Elements;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MockMvc;

/** FE-007·FE-049 수용 기준: 자세한 분석(소제목마다 블록을 온 순서대로, 04 §7.6)을 W10이 접지 않고 그린다(W9는 FE-046에서 뺌, DEC-50·DEC-51). */
@WebSliceTest
class DetailPagesTest {

    private static final Pattern FLOW_RULE = Pattern.compile("([^{}]*\\.detail-flow[^{}]*)\\{([^{}]*)}");

    @Autowired
    MockMvc mvc;

    String render(String page, String scenario) throws Exception {
        return mvc.perform(get(ArchivePageProbeController.PATH + page).param("scenario", scenario))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();
    }

    /** 화면의 자세한 분석. 하나뿐이고 소개 글 바로 안에 있으며 접는 요소 안이 아니다. */
    static Element body(String html) {
        Elements bodies = Jsoup.parse(html).select(".detail-body");
        assertThat(bodies).hasSize(1);
        Element body = bodies.first();
        assertThat(body.is("section.repo-intro > div.detail-body")).isTrue();
        assertThat(body.closest("details")).isNull();
        return body;
    }

    @Test
    void 소제목마다_블록이_온_순서대로_있고_목차와_번호와_id가_없다() throws Exception {
        assertDetail(body(render("repo", "new-detail")), ArchivePageProbeController.detailView());
    }

    @Test
    void 조각은_사이_공백_없이_strong_code_글자로_나온다() throws Exception {
        String html = render("repo", "new-detail");
        assertThat(html).contains("<p><code>a</code>b<strong>c</strong></p>");
        assertThat(html).contains("<p><strong>Strata</strong>는 설정 파일을 읽는 도구예요.</p>");
        assertThat(html).contains("<span class=\"detail-flow__desc\">파일 하나를 <strong>고쳐요</strong></span>");
        assertThat(html).contains("<p class=\"detail-columns__result\"><strong>빨라요</strong></p>");
    }

    @Test
    void 조각의_HTML은_이스케이프되고_문단_안_요소는_strong_code뿐이다() throws Exception {
        String html = render("repo", "new-detail");
        assertThat(html).contains("<p>&lt;script&gt;alert(1)&lt;/script&gt;</p>");
        Document doc = Jsoup.parse(html);
        assertThat(doc.select("script")).isEmpty();
        Elements inParagraphs = doc.select("section.detail-section p *");
        assertThat(inParagraphs).isNotEmpty();
        assertThat(inParagraphs.stream().map(Element::tagName).distinct().toList())
                .containsExactlyInAnyOrder("strong", "code");
    }

    @Test
    void 소제목_버전_줄_목록_흐름_칸_예시_상자의_HTML도_글자_그대로다() throws Exception {
        String xss = ArchivePageProbeController.DETAIL_XSS;
        Element section = body(render("repo", "new-detail")).child(2);
        for (String place : List.of(
                "> p:not([class])",
                "> p.detail-release",
                "> .detail-release + .detail-list > li",
                "> .detail-list + .detail-list > li:first-child",
                "> .detail-list + .detail-list > li:last-child > code",
                ".detail-flow__name",
                ".detail-flow__desc",
                ".detail-columns > figcaption",
                ".detail-columns__cell:first-child > .detail-columns__name",
                ".detail-columns__cell:first-child > .detail-columns__line",
                ".detail-columns__result",
                "> pre.detail-code > code")) {
            assertThat(section.select(place)).as(place).singleElement().satisfies(e -> {
                assertThat(e.wholeText()).isEqualTo(xss);
                assertThat(e.children()).isEmpty();
            });
        }
        assertThat(section.selectFirst("> h3").text()).endsWith(xss);
    }

    @Test
    void 예시_상자는_공백과_줄바꿈과_표시를_글자_그대로_둔다() throws Exception {
        String html = render("repo", "new-detail");
        assertThat(html)
                .contains("<pre class=\"detail-code\"><code>  $ strata **run** `x`\n\n\tdone  &lt;ok&gt;</code></pre>");
        assertThat(RenderedCss.rule(RenderedCss.publicPage(mvc), ".detail-code"))
                .contains("white-space: pre-wrap;", "overflow-wrap: anywhere;", "font-family: var(--font-mono);")
                .doesNotContain("overflow-x", "overflow:");
    }

    @Test
    void 단계나_칸이_빈_블록은_아무것도_그리지_않는다() throws Exception {
        Element section = body(render("repo", "empty-blocks")).child(0);
        assertThat(section.children())
                .extracting(Element::outerHtml)
                .containsExactly("<h3>빈 블록</h3>", "<p>앞</p>", "<p>뒤</p>");
    }

    @Test
    void 이전_줄글은_pre_line_문단_하나이고_둘_다_없으면_자세한_분석이_없다() throws Exception {
        Element body = body(render("repo", "prose-detail"));
        assertThat(body.children()).hasSize(1);
        assertThat(body.child(0).is("p.pre-line")).isTrue();
        assertThat(body.child(0).wholeText()).isEqualTo("줄글 자세한 분석\n둘째 줄");
        assertThat(Jsoup.parse(render("repo", "no-body")).select(".detail-body, .detail-section"))
                .isEmpty();
    }

    @Test
    void 소제목은_폭과_상관없이_19px이고_본문_위에_선이_없다() throws Exception {
        String css = RenderedCss.publicPage(mvc);
        assertThat(RenderedCss.declaration(css, ".detail-section h3", "font-size"))
                .isEqualTo("1.1875rem");
        assertThat(RenderedCss.declaration(css, ".detail-section h3", "line-height"))
                .isEqualTo("1.4");
        assertThat(css).containsOnlyOnce(".detail-section h3");
        assertThat(RenderedCss.withoutMedia(css)).contains(".detail-section h3");
        assertThat(RenderedCss.rule(css, ".detail-body")).doesNotContain("border");
    }

    @Test
    void 펼치기와_목차의_CSS와_스크립트가_남아_있지_않다() throws Exception {
        assertThat(RenderedCss.publicPage(mvc))
                .doesNotContain(".intro-detail", ".detail-toc", ".detail-end", ".detail-section__num");
        mvc.perform(get("/js/detail.js")).andExpect(status().isNotFound());
    }

    @Test
    void 나란히_놓는_그림은_좁은_화면에서_쌓이고_연결_화살표가_아래를_향한다() throws Exception {
        String css = RenderedCss.publicPage(mvc);
        assertThat(RenderedCss.declaration(css, ".detail-columns__cell", "border"))
                .as("어두운 화면에서도 칸이 상자와 구분되는 테두리 (gitjoop-docs#355)")
                .isEqualTo("var(--border-thin) solid var(--card-line)");
        String arrow = ".detail-columns--linked .detail-columns__cell:not(:last-child)::after";
        String narrow = RenderedCss.withoutMedia(css);
        assertThat(RenderedCss.declaration(narrow, ".detail-columns__row", "grid-template-columns"))
                .as("2칸 비교는 늘 나란히")
                .isEqualTo("repeat(2, minmax(0, 1fr))");
        assertThat(RenderedCss.declaration(
                        narrow,
                        ".detail-columns--linked .detail-columns__row,\n.detail-columns--three .detail-columns__row",
                        "grid-template-columns"))
                .isEqualTo("minmax(0, 1fr)");
        assertThat(RenderedCss.declaration(narrow, arrow, "content")).isEqualTo("\"↓\"");
        assertThat(css)
                .containsPattern("(?s)@media \\(min-width: 40em\\) \\{\\s*"
                        + "\\.detail-columns--linked \\.detail-columns__row \\{\\s*grid-template-columns: repeat\\(2, minmax\\(0, 1fr\\)\\);\\s*}\\s*"
                        + "\\.detail-columns--three \\.detail-columns__row \\{\\s*grid-template-columns: repeat\\(3, minmax\\(0, 1fr\\)\\);\\s*}\\s*"
                        + "\\.detail-columns--linked [^{]*::after \\{\\s*content: \"→\";");
    }

    @Test
    void 흐름_번호는_seat_바탕_동그라미이고_단계에는_상자가_없다() throws Exception {
        String css = RenderedCss.publicPage(mvc);
        String num = ".detail-flow__num";
        assertThat(RenderedCss.declaration(css, num, "border-radius")).isEqualTo("var(--radius-pill)");
        assertThat(RenderedCss.declaration(css, num, "width")).isEqualTo("1.75rem");
        assertThat(RenderedCss.declaration(css, num, "height")).isEqualTo("1.75rem");
        assertThat(RenderedCss.rule(css, num))
                .contains("background: var(--seat);", "color: var(--on-paper);")
                .doesNotContain("border:", "font-family");
        assertThat(flowRules(css).get(".detail-flow__step")).isNotNull().doesNotContain("border", "background");
    }

    @Test
    void 흐름은_화면_폭과_상관없이_세로이고_잇는_선은_마지막이_아닌_단계에만_있다() throws Exception {
        String css = RenderedCss.withoutComments(RenderedCss.publicPage(mvc));
        Map<String, String> rules = flowRules(css);
        assertThat(flowRules(RenderedCss.withoutMedia(css)))
                .as("@media 안 흐름 규칙 없음")
                .isEqualTo(rules);
        assertThat(rules.keySet().stream().filter(s -> s.contains("::")).toList())
                .containsExactly(".detail-flow__step:not(:last-child)::after");
        assertThat(rules.get(".detail-flow__step:not(:last-child)::after"))
                .contains("content: \"\";", "width: var(--border-flow);", "background: var(--seat);");
        assertThat(String.join("\n", rules.values())).doesNotContain("↓", "→", "flex-direction: row");
    }

    @Test
    void 흐름_규칙_모으기는_미디어_쿼리_안_규칙도_찾는다() {
        String css =
                ".detail-flow__step { top: 0; }\n@media (min-width: 40em) {\n    .detail-flow__step { top: 1px; }\n}\n";
        assertThat(flowRules(css)).isNotEqualTo(flowRules(RenderedCss.withoutMedia(css)));
    }

    /** 샘플 {@code repo}는 블록 여섯 가지가 든 version 2 글, {@code repo-dated}는 DEC-51 전 소제목 형식이다. */
    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"repo", "repo-dated"})
    void W10_소개_글도_같은_구성으로_그린다(String scenario) throws Exception {
        DetailView view = new RepoPageSamples("https://gitjoop.test")
                .repoPage(scenario)
                .intro()
                .card()
                .detailView();
        assertThat(view).isNotNull();
        Element body = body(render("repo", scenario));
        assertDetail(body, view);
        if (scenario.equals("repo")) {
            for (String kind : List.of(
                    "section > p:not([class])",
                    ".detail-list",
                    ".detail-flow",
                    ".detail-columns:not(.detail-columns--linked)",
                    ".detail-columns--linked.detail-columns--three",
                    ".detail-code",
                    ".detail-release + .detail-list")) {
                assertThat(body.select(kind)).as(kind).isNotEmpty();
            }
        }
    }

    /** 샘플 {@code digest-full}의 첫 카드는 흐름이 든 DEC-51 전 소제목 형식이다. */
    @Test
    void W10은_DEC_51_전에_쓴_흐름이_든_글도_빠짐없이_그린다() throws Exception {
        DetailView view = new DigestSamples("https://gitjoop.test")
                .digestFull()
                .newRepos()
                .getFirst()
                .detailView();
        assertThat(view).isNotNull();
        assertThat(view.version()).isEqualTo(1);
        assertThat(view.sections()).anyMatch(s -> s.blocks().stream().anyMatch(DetailBlockView::hasSteps));
        assertDetail(body(render("repo", "digest-full")), view);
    }

    /** 소제목(번호·id 없음)과, 블록마다 있어야 할 요소가 같은 순서로 있고 남는 요소가 없다. */
    static void assertDetail(Element body, DetailView view) {
        assertThat(body.select("[id], nav, details, h4")).isEmpty();
        assertThat(body.children()).hasSize(view.sections().size()).allMatch(e -> e.is("section.detail-section"));
        for (int i = 0; i < view.sections().size(); i++) {
            DetailSectionView s = view.sections().get(i);
            Elements children = body.child(i).children();
            assertThat(children.first().is("h3")).isTrue();
            assertThat(children.first().text()).isEqualTo(s.heading());
            int next = 1;
            for (DetailBlockView block : s.blocks()) {
                if (block.hasText()) {
                    Element p = children.get(next++);
                    assertThat(p.is("p:not([class])")).isTrue();
                    assertThat(p.wholeText()).isEqualTo(text(block.text().spans()));
                }
                if (block.hasReleaseLabel()) {
                    Element p = children.get(next++);
                    assertThat(p.is("p.detail-release")).isTrue();
                    assertThat(p.text()).isEqualTo(block.releaseLabel());
                }
                if (block.hasItems()) {
                    Element list = children.get(next++);
                    assertThat(list.is("ul.detail-list")).isTrue();
                    assertThat(wholeTexts(list.select("> li"))).isEqualTo(texts(block.items()));
                }
                if (block.hasSteps()) {
                    assertFlow(children.get(next++), block.steps());
                }
                if (block.hasColumns()) {
                    assertColumns(children.get(next++), block.columns());
                }
                if (block.hasCode()) {
                    Element pre = children.get(next++);
                    assertThat(pre.is("pre.detail-code")).isTrue();
                    assertThat(pre.children()).hasSize(1);
                    assertThat(pre.child(0).is("code")).isTrue();
                    assertThat(pre.wholeText()).isEqualTo(block.code());
                }
            }
            assertThat(children).as(s.heading()).hasSize(next);
        }
    }

    static void assertFlow(Element figure, List<FlowStepView> expected) {
        assertThat(figure.is("figure.detail-flow")).isTrue();
        Elements steps = figure.select("ol.detail-flow__steps > li.detail-flow__step");
        assertThat(steps).hasSize(expected.size());
        for (int i = 0; i < steps.size(); i++) {
            FlowStepView step = expected.get(i);
            Element li = steps.get(i);
            assertThat(li.child(0).is("span.detail-flow__num")).isTrue();
            assertThat(li.child(0).text()).isEqualTo(step.number());
            assertThat(li.child(1).is("strong.detail-flow__name")).isTrue();
            assertThat(li.child(1).text()).isEqualTo(step.name());
            assertThat(li.child(2).is("span.detail-flow__desc")).isTrue();
            assertThat(li.child(2).text()).isEqualTo(text(step.description()));
            assertThat(li.wholeText())
                    .as("번호·이름·설명 사이 공백 하나")
                    .isEqualTo(step.number() + " " + step.name() + " " + text(step.description()));
        }
    }

    static void assertColumns(Element figure, DetailColumnsView expected) {
        assertThat(figure.is("figure.detail-columns")).isTrue();
        assertThat(figure.hasClass("detail-columns--linked")).isEqualTo(expected.linked());
        assertThat(figure.hasClass("detail-columns--three")).isEqualTo(expected.three());
        assertThat(wholeTexts(figure.select("> figcaption")))
                .isEqualTo(texts(Stream.ofNullable(expected.caption()).toList()));
        assertThat(wholeTexts(figure.select("> p.detail-columns__result")))
                .isEqualTo(texts(Stream.ofNullable(expected.result()).toList()));
        Elements cells = figure.select("> .detail-columns__row > .detail-columns__cell");
        assertThat(cells).hasSize(expected.columns().size());
        for (int i = 0; i < cells.size(); i++) {
            DetailColumnView column = expected.columns().get(i);
            assertThat(cells.get(i).select("> strong.detail-columns__name").eachText())
                    .containsExactly(column.name());
            assertThat(wholeTexts(cells.get(i).select("> span.detail-columns__line")))
                    .isEqualTo(texts(column.lines()));
        }
        assertThat(figure.text()).as("화살표는 CSS가 그린다").doesNotContain("→", "↓");
    }

    static List<String> wholeTexts(Elements elements) {
        return elements.stream().map(Element::wholeText).toList();
    }

    static List<String> texts(List<ParagraphView> paragraphs) {
        return paragraphs.stream().map(p -> text(p.spans())).toList();
    }

    /** 선택자에 {@code .detail-flow}가 든 규칙(미디어 쿼리 안도)의 선언. 같은 선택자는 이어 붙인다. */
    static Map<String, String> flowRules(String css) {
        Map<String, String> rules = new LinkedHashMap<>();
        Matcher m = FLOW_RULE.matcher(RenderedCss.withoutComments(css));
        while (m.find()) {
            rules.merge(m.group(1).strip(), m.group(2), String::concat);
        }
        assertThat(rules).as("흐름 그림 규칙").isNotEmpty();
        return rules;
    }

    static String text(List<InlineSpan> spans) {
        return String.join("", spans.stream().map(InlineSpan::text).toList());
    }
}
