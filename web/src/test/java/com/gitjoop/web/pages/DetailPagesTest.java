package com.gitjoop.web.pages;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.gitjoop.core.sample.DigestSamples;
import com.gitjoop.core.sample.RepoPageSamples;
import com.gitjoop.core.view.DetailSectionView;
import com.gitjoop.core.view.DetailView;
import com.gitjoop.core.view.FlowStepView;
import com.gitjoop.core.view.InlineSpan;
import com.gitjoop.core.view.RepoCardView;
import com.gitjoop.web.WebSliceTest;
import com.gitjoop.web.rules.RenderedCss;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.jsoup.select.Elements;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MockMvc;

/** FE-007 수용 기준: 자세한 분석(목차·소제목·문단 조각·흐름 그림, 04 §7.6)을 W9·W10이 그린다. */
@WebSliceTest
class DetailPagesTest {

    /** 04 §7.6: 요약에 두 문구와 꺾쇠. 문구 하나만 보이는 것은 CSS가 한다. */
    private static final String FOLD_SUMMARY = "<summary><span class=\"intro-detail__open\">자세한 분석 펼치기</span>"
            + "<span class=\"intro-detail__close\">자세한 분석 접기</span><svg class=\"icon icon--chevron\"";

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

    Element card(Document doc, String anchorId) {
        Element card = doc.getElementById(anchorId);
        assertThat(card).as(anchorId).isNotNull();
        return card;
    }

    @Test
    void 새_형식_카드는_목차_링크가_소제목마다_있고_같은_문서의_소제목_구역으로_간다() throws Exception {
        Document doc = Jsoup.parse(render("archive-detail", "detail"));
        assertDetail(doc, card(doc, ArchivePageProbeController.DETAIL_ANCHOR), ArchivePageProbeController.detailView());
    }

    @Test
    void 조각은_사이_공백_없이_strong_code_글자로_나온다() throws Exception {
        String html = render("archive-detail", "detail");
        assertThat(html).contains("<p><code>a</code>b<strong>c</strong></p>");
        assertThat(html).contains("<p><strong>Strata</strong>는 설정 파일을 읽는 도구예요.</p>");
        assertThat(html).contains("<span class=\"detail-flow__desc\">파일 하나를 <strong>고쳐요</strong></span>");
    }

    @Test
    void 조각의_HTML은_이스케이프되고_문단_안_요소는_strong_code뿐이다() throws Exception {
        String html = render("archive-detail", "detail");
        assertThat(html).contains("<p>&lt;script&gt;alert(1)&lt;/script&gt;</p>");
        Document doc = Jsoup.parse(html);
        assertThat(doc.select("script").eachAttr("src")).containsExactly("/js/detail.js");
        Elements inParagraphs = doc.select("section.detail-section p *");
        assertThat(inParagraphs).isNotEmpty();
        assertThat(inParagraphs.stream().map(Element::tagName).distinct().toList())
                .containsExactlyInAnyOrder("strong", "code");
    }

    @Test
    void 흐름은_흐름_있는_소제목에만_마지막_문단_뒤에_단계_순서대로_있다() throws Exception {
        Document doc = Jsoup.parse(render("archive-detail", "detail"));
        Element detail = card(doc, ArchivePageProbeController.DETAIL_ANCHOR).selectFirst("details.intro-detail");
        assertThat(detail).isNotNull();
        for (DetailSectionView s : ArchivePageProbeController.detailView().sections()) {
            Element section = detail.getElementById(s.anchorId());
            assertThat(section).as(s.anchorId()).isNotNull();
            Elements figures = section.select("figure.detail-flow");
            if (s.flow().isEmpty()) {
                assertThat(figures).as(s.heading()).isEmpty();
                continue;
            }
            assertThat(figures).as(s.heading()).hasSize(1);
            Element figure = figures.first();
            assertThat(figure.parent()).isEqualTo(section);
            assertThat(section.select("> p").last().elementSiblingIndex()).isLessThan(figure.elementSiblingIndex());
            Elements steps = figure.select("ol.detail-flow__steps > li.detail-flow__step");
            assertThat(steps).hasSize(s.flow().size());
            for (int i = 0; i < steps.size(); i++) {
                FlowStepView step = s.flow().get(i);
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
    }

    @Test
    void 이전_줄글_카드는_pre_line_문단_하나이고_둘_다_없으면_details가_없다() throws Exception {
        Document doc = Jsoup.parse(render("archive-detail", "detail"));
        Element prose = card(doc, "old--prose").selectFirst("details.intro-detail");
        assertThat(prose).isNotNull();
        Element body = onlyBody(prose);
        assertThat(body.children()).hasSize(1);
        assertThat(body.child(0).is("p.pre-line")).isTrue();
        assertThat(body.child(0).wholeText()).isEqualTo("줄글 자세한 분석\n둘째 줄");
        assertThat(prose.select("nav.detail-toc, section.detail-section")).isEmpty();
        assertThat(card(doc, "no--detail").select("details")).isEmpty();
    }

    @Test
    void 펼친_안쪽은_summary_다음의_detail_body와_글_끝_접기다() throws Exception {
        Document doc = Jsoup.parse(render("archive-detail", "detail"));
        Elements details = doc.select("details.intro-detail");
        assertThat(details).hasSize(2);
        for (Element d : details) {
            onlyBody(d);
        }
        Element body =
                onlyBody(card(doc, ArchivePageProbeController.DETAIL_ANCHOR).selectFirst("details"));
        assertThat(body.child(0).is("nav.detail-toc")).isTrue();
        assertThat(body.select("> section.detail-section"))
                .hasSize(ArchivePageProbeController.detailView().sections().size());
    }

    @Test
    void 목차와_소제목_번호는_고정폭_굵게_star_text다() throws Exception {
        String css = RenderedCss.publicPage(mvc);
        String selector = ".detail-toc__num,\n.detail-section__num";
        assertThat(RenderedCss.declaration(css, selector, "font-family")).isEqualTo("var(--font-mono)");
        assertThat(RenderedCss.declaration(css, selector, "font-weight")).isEqualTo("700");
        assertThat(RenderedCss.declaration(css, selector, "color")).isEqualTo("var(--star-text)");
        assertThat(RenderedCss.declaration(
                        css, ".burrow .detail-toc__num,\n.burrow .detail-section__num", "font-family"))
                .as("땅굴 화면은 본문 글꼴")
                .isEqualTo("inherit");
        assertThat(RenderedCss.declaration(css, ".burrow", "--star-text")).isEqualTo("var(--ink)");
    }

    @Test
    void 땅굴_화면의_소제목은_폭과_상관없이_19px이고_W10은_그대로다() throws Exception {
        String css = RenderedCss.publicPage(mvc);
        assertThat(RenderedCss.declaration(css, ".burrow .detail-section h4", "font-size"))
                .isEqualTo("1.1875rem");
        assertThat(RenderedCss.declaration(css, ".detail-section h4", "font-size"))
                .isEqualTo("1.0625rem");
        assertThat(css).containsOnlyOnce(".burrow .detail-section h4");
        assertThat(RenderedCss.withoutMedia(css)).contains(".burrow .detail-section h4");
    }

    @Test
    void 흐름_번호는_2px_테두리_동그라미이고_단계에는_상자가_없다() throws Exception {
        String css = RenderedCss.publicPage(mvc);
        String num = ".detail-flow__num";
        assertThat(RenderedCss.declaration(css, num, "border")).isEqualTo("var(--border-thick) solid var(--border)");
        assertThat(RenderedCss.declaration(css, num, "border-radius")).isEqualTo("var(--radius-pill)");
        assertThat(RenderedCss.declaration(css, num, "width")).isEqualTo("1.75rem");
        assertThat(RenderedCss.declaration(css, num, "height")).isEqualTo("1.75rem");
        assertThat(RenderedCss.rule(css, ".burrow .detail-flow__num"))
                .contains("border: 0;", "background: var(--seat);", "color: var(--on-paper);");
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
                .containsExactly(
                        ".detail-flow__step:not(:last-child)::after",
                        ".burrow .detail-flow__step:not(:last-child)::after");
        assertThat(rules.get(".detail-flow__step:not(:last-child)::after"))
                .contains("content: \"\";", "width: var(--border-thick);", "background: var(--border);");
        assertThat(rules.get(".burrow .detail-flow__step:not(:last-child)::after"))
                .contains("width: var(--border-flow);", "background: var(--seat);");
        assertThat(String.join("\n", rules.values())).doesNotContain("↓", "→", "flex-direction: row");
    }

    @Test
    void 흐름_규칙_모으기는_미디어_쿼리_안_규칙도_찾는다() {
        String css =
                ".detail-flow__step { top: 0; }\n@media (min-width: 40em) {\n    .detail-flow__step { top: 1px; }\n}\n";
        assertThat(flowRules(css)).isNotEqualTo(flowRules(RenderedCss.withoutMedia(css)));
    }

    @Test
    void W10_가장_최근_소개도_같은_구성으로_그린다() throws Exception {
        Document doc = Jsoup.parse(render("repo", "repo"));
        RepoCardView intro = new RepoPageSamples("https://gitjoop.test")
                .repoPage("repo")
                .latestDetail()
                .card();
        assertThat(intro.detailView()).isNotNull();
        assertDetail(
                doc,
                card(doc, intro.anchorId()),
                intro.detailView(),
                "<summary>그날 쓴 분석 펼치기 <span class=\"intro-detail__note\">그날 기준이라 지금과 다를 수 있어요</span></summary>",
                true);
    }

    @Test
    void W9_full_새_형식_카드가_샘플_소제목을_그린다() throws Exception {
        Document doc = Jsoup.parse(render("archive-detail", "full"));
        RepoCardView first = new DigestSamples("https://gitjoop.test")
                .digestFull()
                .newRepos()
                .getFirst();
        assertThat(first.detailView()).isNotNull();
        assertDetail(doc, card(doc, first.anchorId()), first.detailView());
    }

    /** 목차 링크 수·href·목적지, 소제목 h4 글자와 문단 글자. */
    void assertDetail(Document doc, Element card, DetailView view) {
        assertDetail(doc, card, view, FOLD_SUMMARY, false);
    }

    /** W10은 요약 문구가 다르고 상자 뒤에 그날 소개 링크가 있다(04 §7.7, FE-018). */
    void assertDetail(Document doc, Element card, DetailView view, String summary, boolean dayLink) {
        Element details = card.selectFirst("details.intro-detail");
        assertThat(details).isNotNull();
        assertThat(details.child(0).outerHtml().replaceAll("\\s*\\n\\s*", "")).startsWith(summary);
        Element body = dayLink ? bodyThenDayLink(details) : onlyBody(details);
        Element toc = body.selectFirst("> nav.detail-toc");
        assertThat(toc).isNotNull();
        assertThat(toc.attr("aria-label")).isEqualTo("자세한 분석 목차");
        assertThat(toc.selectFirst("p.detail-toc__title").text()).isEqualTo("목차");
        Elements links = toc.select("ul > li > a");
        assertThat(links).hasSize(view.sections().size());
        Elements sections = body.select("> section.detail-section");
        assertThat(sections).hasSize(view.sections().size());
        for (int i = 0; i < links.size(); i++) {
            DetailSectionView s = view.sections().get(i);
            assertThat(links.get(i).attr("href")).isEqualTo("#" + s.anchorId());
            String visible = s.number() + ". " + s.heading();
            assertThat(links.get(i).text()).isEqualTo(visible);
            assertThat(links.get(i).selectFirst("> span.detail-toc__num").text())
                    .isEqualTo(s.number() + ".");
            Element target = doc.getElementById(s.anchorId());
            assertThat(target).as(s.anchorId()).isEqualTo(sections.get(i));
            assertThat(target.is("section.detail-section")).isTrue();
            assertThat(target.selectFirst("> h4").text()).isEqualTo(visible);
            assertThat(target.selectFirst("> h4 > span.detail-section__num").text())
                    .isEqualTo(s.number() + ".");
            assertThat(target.select("> p").eachText())
                    .containsExactlyElementsOf(s.paragraphs().stream()
                            .map(p -> text(p.spans()).strip())
                            .toList());
        }
    }

    /** W9: summary, div.detail-body, 요약 줄로 가는 접기 링크 셋. */
    Element onlyBody(Element details) {
        assertThat(details.children()).hasSize(3);
        assertThat(details.id()).endsWith(":detail");
        Element end = details.child(2);
        assertThat(end.is("p.detail-end")).isTrue();
        assertThat(end.select("> a[data-detail-close]").eachText()).containsExactly("접기");
        assertThat(end.select("> a").attr("href")).isEqualTo("#" + details.id());
        assertThat(details.child(0).tagName()).isEqualTo("summary");
        Element body = details.child(1);
        assertThat(body.is("div.detail-body")).isTrue();
        return body;
    }

    /** W10: summary, div.detail-body, 그날 소개 링크 줄 셋. */
    Element bodyThenDayLink(Element details) {
        assertThat(details.children()).hasSize(3);
        assertThat(details.child(0).tagName()).isEqualTo("summary");
        Element body = details.child(1);
        assertThat(body.is("div.detail-body")).isTrue();
        assertThat(details.child(2).is("p.detail-day")).isTrue();
        return body;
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
