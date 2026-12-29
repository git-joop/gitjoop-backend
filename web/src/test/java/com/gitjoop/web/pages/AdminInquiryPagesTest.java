package com.gitjoop.web.pages;

import static com.gitjoop.web.admin.access.AdminRequests.admin;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.gitjoop.core.sample.AdminSamples;
import com.gitjoop.core.view.admin.AdminInquiryListView;
import com.gitjoop.core.view.admin.AdminInquiryRowView;
import com.gitjoop.web.WebSliceTest;
import com.gitjoop.web.rules.RenderedCss;
import java.nio.charset.StandardCharsets;
import java.util.List;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MockMvc;

/** FE-065 수용 기준: 관리 문의 화면 A9와 메뉴의 문의 수(04-ui-design.md §10.1~§10.3). */
@WebSliceTest
class AdminInquiryPagesTest {

    @Autowired
    MockMvc mvc;

    final AdminSamples samples = new AdminSamples("https://gitjoop.test");

    String html(String page, String scenario, String... params) throws Exception {
        var request = get(AdminPageProbeController.PATH + page).param("scenario", scenario);
        for (int i = 0; i < params.length; i += 2) {
            request.param(params[i], params[i + 1]);
        }
        return mvc.perform(request)
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString(StandardCharsets.UTF_8);
    }

    Document render(String scenario) throws Exception {
        return Jsoup.parse(html("inquiries", scenario));
    }

    String css() throws Exception {
        return RenderedCss.linked(mvc, html("inquiries", "list"), r -> admin(r, "localhost:19090"));
    }

    static String resolved(String css, String selector, String property) {
        return RenderedCss.resolve(RenderedCss.declaration(css, selector, property), RenderedCss.rootVariables(css));
    }

    static List<String> links(Document doc, String selector) {
        return doc.select(selector).stream()
                .map(a -> a.text() + " " + a.attr("href"))
                .toList();
    }

    static List<String> mainChildren(Document doc) {
        return doc.selectFirst("main").children().stream()
                .map(e -> e.className().isEmpty() ? e.tagName() : e.tagName() + "." + e.className())
                .toList();
    }

    // ── A9 구성 ────────────────────────────────────────────

    @Test
    void 목록은_거르기_표_쪽_링크_안내_순서다() throws Exception {
        Document doc = render("list");
        assertThat(mainChildren(doc)).containsExactly("h1", "nav.filters", "div.table-wrap", "nav.pager", "p.hint");
        assertThat(doc.select("h1").text()).isEqualTo("문의");
        assertThat(doc.select("main p.hint").text()).isEqualTo("받은 지 1년이 지나면 저절로 지워져요.");
        assertThat(links(doc, "nav.filters a"))
                .containsExactly(
                        "전체 /admin/inquiries",
                        "확인 안 함 /admin/inquiries?filter=unchecked",
                        "오류 신고 /admin/inquiries?filter=bug",
                        "의견 /admin/inquiries?filter=opinion",
                        "기타 /admin/inquiries?filter=other");
        assertThat(doc.select("table.inquiries thead th").eachText()).containsExactly("번호", "받은 시각", "종류", "내용", "상태");
    }

    @Test
    void 줄마다_번호_시각_종류_내용_상태와_앵커가_샘플_값대로_나온다() throws Exception {
        for (String scenario : List.of("list", "filtered")) {
            List<AdminInquiryRowView> rows =
                    samples.adminInquiries(scenario).model().rows();
            List<Element> trs = render(scenario).select("table.inquiries tbody tr");
            assertThat(trs).hasSameSizeAs(rows);
            for (int i = 0; i < rows.size(); i++) {
                AdminInquiryRowView row = rows.get(i);
                List<Element> cells = trs.get(i).select("> td");
                assertThat(trs.get(i).id()).isEqualTo(row.anchorId());
                assertThat(cells).hasSize(5);
                assertThat(cells.get(0).text()).isEqualTo(Long.toString(row.id()));
                assertThat(cells.get(1).text()).isEqualTo(row.receivedAtLabel());
                assertThat(cells.get(2).text()).isEqualTo(row.kindLabel());
                assertThat(cells.get(3).selectFirst("pre").wholeText()).isEqualTo(row.content());
                assertThat(cells.get(4).text()).isEqualTo(row.checked() ? "확인함 확인 취소" : "확인 안 함 확인함으로 표시");
            }
        }
    }

    @Test
    void 비었으면_거르기와_빈_목록과_안내만_있다() throws Exception {
        Document doc = render("empty");
        assertThat(mainChildren(doc)).containsExactly("h1", "nav.filters", "p.empty", "p.hint");
        assertThat(doc.select("p.empty").text()).isEqualTo("문의가 없어요.");
        assertThat(render("list").select("p.empty")).isEmpty();
    }

    @Test
    void 쪽_링크는_앞_번호_뒤이고_지금_쪽에_aria_current가_있으며_한_쪽이면_없다() throws Exception {
        Document doc = render("list");
        assertThat(doc.select("nav.pager a").stream()
                        .map(a -> a.attr("aria-label") + "|" + a.text() + "|" + a.attr("href") + "|"
                                + a.attr("aria-current")))
                .containsExactly(
                        "이전 페이지|‹|/admin/inquiries|", "|1|/admin/inquiries|", "|2|/admin/inquiries?page=2|page");
        assertThat(render("filtered").select("nav.pager")).isEmpty();
    }

    // ── 구별 ──────────────────────────────────────────────

    @ParameterizedTest
    @CsvSource({"list, 전체", "filtered, 확인 안 함", "empty, 전체"})
    void 고른_거르기_하나에만_aria_current가_true이고_채운_모양이다(String scenario, String label) throws Exception {
        assertThat(render(scenario).select("nav.filters a[aria-current]"))
                .singleElement()
                .satisfies(a -> {
                    assertThat(a.attr("aria-current")).isEqualTo("true");
                    assertThat(a.text()).isEqualTo(label);
                });
        String css = css();
        String chosen = resolved(css, ".button-link[aria-current]", "background");
        assertThat(chosen).isNotEqualTo(resolved(css, "button, .button-link", "background"));
        assertThat(AdminPagesTest.contrast(resolved(css, ".button-link[aria-current]", "color"), chosen))
                .isGreaterThanOrEqualTo(4.5);
    }

    @Test
    void 확인하지_않은_줄만_바탕이_다르고_글자로도_구별된다() throws Exception {
        for (Element tr : render("list").select("table.inquiries tbody tr")) {
            assertThat(tr.hasClass("is-unchecked"))
                    .as(tr.id())
                    .isEqualTo(tr.select("td").last().selectFirst("span").text().equals("확인 안 함"));
        }
        assertThat(render("list").select("tr.is-unchecked")).hasSize(2);
        String css = css();
        assertThat(resolved(css, "tr.is-unchecked td", "background"))
                .isEqualTo("#eff6ff")
                .isNotEqualTo(resolved(css, "body.admin", "background"));
    }

    // ── 내용 ──────────────────────────────────────────────

    @Test
    void 내용은_줄바꿈을_지키고_태그는_글자이며_긴_글은_감싼다() throws Exception {
        String raw = html("inquiries", "list");
        assertThat(raw).contains("&lt;b&gt;", "&lt;script&gt;").doesNotContain("<b>", "<script");
        Document doc = Jsoup.parse(raw);
        assertThat(doc.select("tr#inquiry-4 pre").first().wholeText()).contains("넘쳐요.\n\n1. 휴대폰");
        assertThat(doc.select("td pre *")).isEmpty();
        String css = css();
        assertThat(RenderedCss.declaration(css, "pre", "white-space")).isEqualTo("pre-wrap");
        assertThat(RenderedCss.declaration(css, "pre", "overflow-wrap")).isEqualTo("anywhere");
    }

    // ── 버튼 폼 ────────────────────────────────────────────

    @ParameterizedTest
    @ValueSource(strings = {"list", "filtered"})
    void 버튼_폼은_반대_상태와_지금_거르기와_쪽을_스크립트_없이_POST로_보낸다(String scenario) throws Exception {
        AdminInquiryListView model = samples.adminInquiries(scenario).model();
        Document doc = render(scenario);
        assertThat(doc.select("script, [onclick], [onsubmit]")).isEmpty();
        for (AdminInquiryRowView row : model.rows()) {
            Element form = doc.selectFirst("tr#" + row.anchorId() + " form");
            assertThat(form.attr("method")).isEqualTo("post");
            assertThat(form.attr("action")).isEqualTo("/admin/inquiries/" + row.id() + "/checked");
            assertThat(form.select("input").stream()
                            .map(i -> i.attr("type") + " " + i.attr("name") + "=" + i.attr("value")))
                    .containsExactly(
                            "hidden checked=" + !row.checked(),
                            "hidden filter=" + model.filter(),
                            "hidden page=" + model.page());
            assertThat(form.select("button[type=submit]").text()).isEqualTo(row.checked() ? "확인 취소" : "확인함으로 표시");
        }
    }

    // ── 메뉴의 문의 수 ───────────────────────────────────────

    @ParameterizedTest(name = "{0}?scenario={1}")
    @CsvSource({
        "runs, empty",
        "run, none",
        "input, none",
        "settings, production",
        "confirm, default",
        "repos, list",
        "repo, none",
        "inquiries, empty"
    })
    void 모든_관리_화면의_메뉴에_문의_수와_낭독_글이_있고_없으면_요소가_없다(String page, String scenario) throws Exception {
        Document doc = Jsoup.parse(html(page, scenario, "unchecked", "12"));
        Element link = doc.selectFirst("nav.menu a[href=/admin/inquiries]");
        assertThat(link.select(".menu__count > [aria-hidden=true]").text()).isEqualTo("12");
        assertThat(link.select(".menu__count > .sr-only").text()).isEqualTo("확인하지 않은 문의 12건");
        assertThat(doc.select(".menu__count")).hasSize(1);

        Document none = Jsoup.parse(html(page, scenario));
        assertThat(none.select(".menu__count, .menu .sr-only")).isEmpty();
        assertThat(none.selectFirst("nav.menu a[href=/admin/inquiries]").wholeText())
                .isEqualTo("문의");
    }

    @Test
    void 문의_수는_빨강_바탕_흰_글자의_둥근_표시다() throws Exception {
        String css = css();
        assertThat(resolved(css, ".menu__count", "background")).isEqualTo("#b91c1c");
        assertThat(resolved(css, ".menu__count", "color")).isEqualTo("#ffffff");
        assertThat(RenderedCss.declaration(css, ".menu__count", "border-radius"))
                .isEqualTo("9px");
        assertThat(AdminPagesTest.contrast("#ffffff", "#b91c1c")).isGreaterThanOrEqualTo(4.5);
    }
}
