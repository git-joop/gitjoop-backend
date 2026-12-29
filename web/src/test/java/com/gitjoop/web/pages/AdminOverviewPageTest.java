package com.gitjoop.web.pages;

import static com.gitjoop.web.admin.access.AdminRequests.admin;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.gitjoop.core.sample.AdminSamples;
import com.gitjoop.core.view.admin.AdminChartBarView;
import com.gitjoop.core.view.admin.AdminChartDayView;
import com.gitjoop.core.view.admin.AdminChartLineView;
import com.gitjoop.core.view.admin.AdminChartTickView;
import com.gitjoop.core.view.admin.AdminChartView;
import com.gitjoop.core.view.admin.AdminDayNumbersView;
import com.gitjoop.core.view.admin.AdminOverviewView;
import com.gitjoop.core.view.admin.AdminTileView;
import com.gitjoop.web.WebSliceTest;
import com.gitjoop.web.rules.RenderedCss;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.stream.Stream;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MockMvc;

/** FE-066 수용 기준: 운영 현황 화면 A8과 그래프(04-ui-design.md §10.2~§10.4). */
@WebSliceTest
class AdminOverviewPageTest {

    @Autowired
    MockMvc mvc;

    final AdminSamples samples = new AdminSamples("https://gitjoop.test");

    String html(String scenario) throws Exception {
        return mvc.perform(get(AdminPageProbeController.PATH + "overview").param("scenario", scenario))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString(StandardCharsets.UTF_8);
    }

    Document render(String scenario) throws Exception {
        return Jsoup.parse(html(scenario));
    }

    AdminOverviewView model(String scenario) {
        return samples.adminOverview(scenario).model();
    }

    String css() throws Exception {
        return RenderedCss.linked(mvc, html("default"), r -> admin(r, "localhost:19090"));
    }

    static String resolved(String css, String selector, String property) {
        return RenderedCss.resolve(RenderedCss.declaration(css, selector, property), RenderedCss.rootVariables(css));
    }

    static List<String> attributes(List<Element> elements, String... names) {
        return elements.stream()
                .map(e -> String.join(
                        " ", Stream.of(names).map(n -> n + "=" + e.attr(n)).toList()))
                .toList();
    }

    // ── A8 구성 ────────────────────────────────────────────

    @Test
    void 문의_알림_타일_그래프_표_순서이고_알림은_확인하지_않은_문의로_간다() throws Exception {
        Document doc = render("default");
        assertThat(doc.selectFirst("main").children().stream().map(e -> e.tagName() + "." + e.className()))
                .containsExactly("h1.", "p.inquiry-alert", "dl.stats", "div.charts", "h2.", "div.table-wrap");
        assertThat(doc.select("h1").text()).isEqualTo("운영 현황");
        assertThat(doc.select("main h2").eachText()).containsExactly("AI 비용", "활성 구독자", "날짜별 숫자");
        Element alert = doc.selectFirst("p.inquiry-alert");
        assertThat(alert.text()).isEqualTo("확인하지 않은 문의가 2건 있어요. 문의 보기");
        assertThat(alert.select("a").text()).isEqualTo("문의 보기");
        assertThat(alert.select("a").attr("href")).isEqualTo("/admin/inquiries?filter=unchecked");
    }

    @Test
    void 확인하지_않은_문의가_없으면_알림_상자가_없다() throws Exception {
        Document doc = render("empty");
        assertThat(doc.select(".inquiry-alert")).isEmpty();
        assertThat(doc.select("main").text()).doesNotContain("확인하지 않은 문의");
    }

    @ParameterizedTest
    @ValueSource(strings = {"default", "empty"})
    void 타일_5개가_이름_값_작은_글씨로_나오고_작은_글씨가_없으면_요소도_없다(String scenario) throws Exception {
        List<AdminTileView> tiles = model(scenario).tiles();
        List<Element> drawn = render(scenario).select("dl.stats > div");
        assertThat(drawn).hasSize(5).hasSameSizeAs(tiles);
        for (int i = 0; i < tiles.size(); i++) {
            AdminTileView tile = tiles.get(i);
            assertThat(drawn.get(i).select("dt").text()).isEqualTo(tile.label());
            assertThat(drawn.get(i).select("dd").stream().map(Element::text).toList())
                    .isEqualTo(Stream.of(tile.value(), tile.note())
                            .filter(text -> text != null)
                            .toList());
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"default", "empty"})
    void 표는_최근_7일이_모델_순서대로이고_칸이_9개다(String scenario) throws Exception {
        List<AdminDayNumbersView> days = model(scenario).days();
        Document doc = render(scenario);
        assertThat(doc.select("table.day-numbers thead th").eachText())
                .containsExactly("날짜", "활성", "새 구독", "해지", "발송 실패", "결과 없는 검색", "소개 글 비용", "저장소 설명 비용", "합계");
        List<Element> rows = doc.select("table.day-numbers tbody tr");
        assertThat(rows).hasSize(7).hasSameSizeAs(days);
        for (int i = 0; i < days.size(); i++) {
            AdminDayNumbersView day = days.get(i);
            assertThat(rows.get(i).select("td").eachText())
                    .containsExactly(
                            day.dateLabel(),
                            day.active(),
                            day.joined(),
                            day.left(),
                            day.sendFailures(),
                            day.emptySearches(),
                            day.introCost(),
                            day.describeCost(),
                            day.totalCost());
        }
    }

    // ── 그래프 ─────────────────────────────────────────────

    @ParameterizedTest
    @ValueSource(strings = {"default", "empty"})
    void 그래프는_서버가_준_좌표를_그대로_쓴다(String scenario) throws Exception {
        List<Element> svgs = render(scenario).select("svg");
        List<AdminChartView> charts =
                List.of(model(scenario).costChart(), model(scenario).subscriberChart());
        assertThat(svgs).hasSize(2);
        for (int i = 0; i < 2; i++) {
            Element svg = svgs.get(i);
            AdminChartView chart = charts.get(i);
            assertThat(svg.attr("viewBox")).isEqualTo("0 0 536 226");
            assertThat(attributes(svg.select("line"), "x1", "x2", "y1", "y2"))
                    .isEqualTo(chart.lines().stream()
                            .map(l -> "x1=40 x2=520 y1=" + l.y() + " y2=" + l.y())
                            .toList());
            assertThat(svg.select("text[text-anchor=end]").stream().map(t -> t.attr("y") + " " + t.text()))
                    .containsExactlyElementsOf(chart.lines().stream()
                            .filter(l -> l.label() != null)
                            .map(l -> l.y() + " " + l.label())
                            .toList());
            assertThat(svg.select("text[text-anchor=middle]").stream()
                            .map(t -> t.attr("x") + " " + t.attr("y") + " " + t.text()))
                    .containsExactlyElementsOf(chart.ticks().stream()
                            .map(t -> t.x() + " 198 " + t.label())
                            .toList());
            List<Element> days = svg.select("g[tabindex=0]");
            assertThat(days).hasSize(30).hasSameSizeAs(chart.days());
            for (int d = 0; d < days.size(); d++) {
                AdminChartDayView day = chart.days().get(d);
                assertThat(attributes(days.get(d).select("rect.chart__slot"), "x", "y", "width", "height"))
                        .containsExactly("x=" + day.x() + " y=10 width=16 height=170");
                assertThat(attributes(days.get(d).select("rect.chart__bar"), "class", "x", "y", "width", "height"))
                        .isEqualTo(day.bars().stream()
                                .map(AdminOverviewPageTest::barAttributes)
                                .toList());
            }
        }
    }

    static String barAttributes(AdminChartBarView bar) {
        return "class=chart__bar chart__bar--" + bar.tone() + " x=" + bar.x() + " y=" + bar.y() + " width=12 height="
                + bar.height();
    }

    @Test
    void 맨_아래_0_줄은_가로줄만_있고_글자가_없다() throws Exception {
        for (Element svg : render("default").select("svg")) {
            assertThat(svg.select("line[y1=180]")).hasSize(1);
            assertThat(svg.select("text[text-anchor=end][y=180]")).isEmpty();
        }
        assertThat(model("default").costChart().lines())
                .extracting(AdminChartLineView::label)
                .containsNull();
        assertThat(model("default").costChart().ticks())
                .extracting(AdminChartTickView::x)
                .containsExactly(48, 272, 512);
    }

    @ParameterizedTest
    @ValueSource(strings = {"default", "empty"})
    void 날짜_칸마다_낭독_이름과_같은_글자의_값이_있고_기록이_없는_날도_있다(String scenario) throws Exception {
        List<Element> svgs = render(scenario).select("svg");
        List<AdminChartView> charts =
                List.of(model(scenario).costChart(), model(scenario).subscriberChart());
        for (int i = 0; i < 2; i++) {
            List<String> tips =
                    charts.get(i).days().stream().map(AdminChartDayView::tip).toList();
            assertThat(tips).anyMatch(tip -> tip.endsWith(" · 기록 없음"));
            List<Element> days = svgs.get(i).select("g[tabindex=0][role=img]");
            assertThat(days).extracting(g -> g.attr("aria-label")).isEqualTo(tips);
            assertThat(days).extracting(g -> g.select("text[y=220]").text()).isEqualTo(tips);
        }
        assertThat(attributes(svgs, "role", "aria-label"))
                .containsExactly("role=group aria-label=최근 30일 날짜별 AI 비용", "role=group aria-label=최근 30일 날짜별 활성 구독자 수");
    }

    @Test
    void 값은_평소에_숨기고_가리키거나_포커스한_칸만_보이며_둘이_겹치면_가리킨_칸만_보인다() throws Exception {
        String css = css();
        assertThat(RenderedCss.declaration(css, ".chart__tip", "visibility")).isEqualTo("hidden");
        assertThat(RenderedCss.declaration(
                        css, ".chart__day:hover .chart__tip, .chart__day:focus .chart__tip", "visibility"))
                .isEqualTo("visible");
        assertThat(RenderedCss.declaration(
                        css, ".chart:has(.chart__day:hover) .chart__day:focus:not(:hover) .chart__tip", "visibility"))
                .isEqualTo("hidden");
        assertThat(resolved(css, ".chart__day:hover .chart__slot, .chart__day:focus .chart__slot", "fill"))
                .isEqualTo("#dbeafe");
    }

    @Test
    void 그래프_칸은_536px보다_좁아지지_않고_720px까지만_넓어진다() throws Exception {
        String css = css();
        assertThat(RenderedCss.declaration(css, ".charts", "grid-template-columns"))
                .isEqualTo("repeat(auto-fit, minmax(536px, 1fr))");
        assertThat(RenderedCss.declaration(css, ".charts > section", "max-width"))
                .isEqualTo("720px");
        assertThat(RenderedCss.declaration(css, ".chart", "width")).isEqualTo("100%");
    }

    @Test
    void 색_이름표는_비용_그래프에만_있고_막대와_같은_색이다() throws Exception {
        List<Element> sections = render("default").select(".charts > section");
        assertThat(sections.get(0).select(".legend li").eachText()).containsExactly("소개 글", "저장소 설명");
        assertThat(sections.get(1).select(".legend")).isEmpty();
        String css = css();
        assertThat(resolved(css, ".legend__mark--intro", "background")).isEqualTo("#2a78d6");
        assertThat(resolved(css, ".chart__bar--intro, .chart__bar--subscribers", "fill"))
                .isEqualTo("#2a78d6");
        assertThat(resolved(css, ".legend__mark--describe", "background")).isEqualTo("#eb6834");
        assertThat(resolved(css, ".chart__bar--describe", "fill")).isEqualTo("#eb6834");
    }

    @Test
    void 그래프_안내_뒤에_기록을_시작한_날이_붙는다() throws Exception {
        String guide = "막대를 가리키면 날짜별 값이 보여요.";
        assertThat(render("default").select(".charts .hint").eachText())
                .containsExactly(
                        guide + " " + model("default").costChart().sinceLabel(),
                        guide + " " + model("default").subscriberChart().sinceLabel());
        assertThat(render("empty").select(".charts .hint").eachText())
                .containsExactly(guide + " 아직 기록이 없어요.", guide + " 아직 기록이 없어요.");
    }

    @Test
    void 스크립트와_style_속성이_없다() throws Exception {
        assertThat(render("default").select("script, style, [style]")).isEmpty();
    }
}
