package com.gitjoop.web.pages;

import static com.gitjoop.web.admin.access.AdminRequests.admin;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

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
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MockMvc;

/** FE-015·BE-075·FE-067 수용 기준: 관리 레포 화면 A6·A7 템플릿(04-ui-design.md §10.2·§10.3, 02-architecture.md §6.5). */
@WebSliceTest
class AdminRepoPagesTest {

    @Autowired
    MockMvc mvc;

    String html(String page, String scenario) throws Exception {
        return mvc.perform(get(AdminPageProbeController.PATH + page).param("scenario", scenario))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString(StandardCharsets.UTF_8);
    }

    Document render(String page, String scenario) throws Exception {
        return Jsoup.parse(html(page, scenario));
    }

    static Stream<Arguments> 레포_화면() {
        return Stream.of(
                Arguments.of("repos", "list"),
                Arguments.of("repos", "search"),
                Arguments.of("repos", "empty"),
                Arguments.of("repo", "described"),
                Arguments.of("repo", "hidden"),
                Arguments.of("repo", "none"),
                Arguments.of("repo", "corrected"),
                Arguments.of("repo", "correction-error"));
    }

    String css() throws Exception {
        return RenderedCss.linked(mvc, html("repo", "corrected"), r -> admin(r, "localhost:19090"));
    }

    static String resolved(String css, String selector, String property) {
        return RenderedCss.resolve(RenderedCss.declaration(css, selector, property), RenderedCss.rootVariables(css));
    }

    static List<String> texts(Document doc, String selector) {
        return doc.select(selector).eachText();
    }

    static List<String> cells(Element row) {
        return row.select("td").stream().map(Element::text).toList();
    }

    static String cellsJoined(Element row) {
        return String.join("|", cells(row));
    }

    static String form(Element form) {
        String hidden = String.join(
                ",",
                form.select("input[type=hidden]").stream()
                        .map(i -> i.attr("name") + "=" + i.attr("value"))
                        .toList());
        return form.attr("method") + " " + form.attr("action") + " [" + hidden + "] "
                + form.select("button").text();
    }

    // ── 공통 ────────────────────────────────────────────────

    @ParameterizedTest(name = "{0}?scenario={1}")
    @MethodSource("레포_화면")
    void 공통_머리와_띠가_있고_스크립트_인라인_style이_없으며_자원은_관리_경로다(String page, String scenario) throws Exception {
        String raw = html(page, scenario);
        Document doc = Jsoup.parse(raw);
        assertThat(doc.select("body.admin > header.admin-top > div.env-band")).hasSize(1);
        assertThat(texts(doc, "nav.menu a")).containsExactly("운영 현황", "날짜별 상태", "저장소", "문의", "설정 확인");
        assertThat(raw).doesNotContainPattern("(?i)<script|\\son[a-z]+=\"|\\sstyle=\"|<style");
        assertThat(doc.select("link[href], img[src], iframe[src], script[src]"))
                .isNotEmpty()
                .allSatisfy(e -> assertThat(e.hasAttr("href") ? e.attr("href") : e.attr("src"))
                        .startsWith("/admin/"));
        assertThat(doc.select("form"))
                .allSatisfy(f -> assertThat(f.attr("action")).startsWith("/admin/"));
    }

    // ── A6 ────────────────────────────────────────────────

    @Test
    void A6은_실행_버튼_줄_비용과_안내_이름_찾기_폼_표_순서다() throws Exception {
        Document doc = render("repos", "list");
        Element main = doc.selectFirst("main");
        List<String> order = main.children().stream().map(Element::tagName).toList();
        assertThat(order).containsExactly("h1", "div", "p", "form", "div");
        assertThat(main.child(0).text()).isEqualTo("저장소");

        Element actions = main.child(1);
        assertThat(actions.select("form").stream().map(AdminRepoPagesTest::form))
                .containsExactly(
                        "post /admin/repo-info/refresh [] 저장소 정보 갱신 실행",
                        "post /admin/repo-descriptions/run [] 저장소 설명 작업 실행");
        assertThat(actions.select(".hint").text()).isEqualTo("오늘 저장소 설명 비용 $0.42");
        assertThat(main.child(2).hasClass("hint")).isTrue();
        assertThat(main.child(2).text())
                .isEqualTo("저장소 정보 갱신은 매일 03:30, 저장소 설명 작업은 매일 08:30에 저절로 돌아요(개발 앱은 스케줄이 꺼져 있어 여기서 돌려요).");

        Element search = main.child(3);
        assertThat(search.attr("method")).isEqualTo("get");
        assertThat(search.attr("action")).isEqualTo("/admin/repos");
        assertThat(search.select("input[name=q]")).hasSize(1);
        assertThat(search.select("input[name=q]").attr("value")).isEmpty();
    }

    @Test
    void A6_표는_04의_칸_이름이고_행마다_A7_링크와_값이_나온다() throws Exception {
        Document doc = render("repos", "list");
        assertThat(texts(doc, "table.repo-list thead th"))
                .containsExactly("저장소", "마지막 소개일", "저장소 설명 상태", "이미지", "정보 기준일");
        List<Element> rows = doc.select("table.repo-list tbody tr");
        assertThat(rows).hasSize(5);
        assertThat(cells(rows.get(0))).containsExactly("acme/turbo-lint", "12/3", "있음 12/2", "있음", "12/3");
        assertThat(rows.get(0).select("a").attr("href")).isEqualTo("/admin/repos/acme/turbo-lint");
        assertThat(rows.get(1).select("td").get(3).text()).isEqualTo("숨김");
        assertThat(rows.get(3).select("td").get(4).text()).isEqualTo("12/2 3일째 못 받음");
        assertThat(rows.get(3).select("td").get(4).select(".reason-detail").text())
                .isEqualTo("3일째 못 받음");
        assertThat(rows.get(4).select("td").get(4).text()).isEmpty();
        assertThat(doc.select("p.empty")).isEmpty();
    }

    @Test
    void A6_q가_있으면_찾기_입력에_그_값이_들어간다() throws Exception {
        Document doc = render("repos", "search");
        assertThat(doc.select("form.search-form input[name=q]").attr("value")).isEqualTo("turbo");
        assertThat(doc.select("table.repo-list tbody tr")).hasSize(1);
    }

    @Test
    void A6_찾아서_0개면_찾는_이름의_레포가_없다는_문구이고_표가_없다() throws Exception {
        Document doc = render("repos", "empty");
        assertThat(texts(doc, "p.empty")).containsExactly("찾는 이름의 저장소가 없어요.");
        assertThat(doc.select("table")).isEmpty();
        assertThat(doc.select("form.search-form input[name=q]").attr("value")).isEqualTo("없는-이름");
    }

    @Test
    void A6_찾지_않았는데_0개면_아직_레포가_없다는_문구이고_표가_없다() throws Exception {
        Document doc = render("repos", "empty-no-query");
        assertThat(texts(doc, "p.empty")).containsExactly("아직 저장소가 없어요.");
        assertThat(doc.select("table")).isEmpty();
    }

    @Test
    void A7_호출_기록이_없으면_AI_호출_기록이_없다는_문구이고_표가_없다() throws Exception {
        Document doc = render("repo", "hidden-no-calls");
        assertThat(texts(doc, "p.empty")).containsExactly("AI 호출 기록이 없어요.");
        assertThat(doc.select("table.calls")).isEmpty();
    }

    // ── A7 ────────────────────────────────────────────────

    @Test
    void A7은_제목_링크_버튼_이미지_설명_판_호출_순서다() throws Exception {
        Document doc = render("repo", "described");
        Element main = doc.selectFirst("main");
        assertThat(main.children().stream().map(Element::tagName))
                .containsExactly("h1", "p", "section", "div", "section", "section", "section", "section");
        assertThat(main.child(0).text()).isEqualTo("acme/turbo-lint");
        assertThat(main.child(1).select("a").stream().map(a -> a.text() + " " + a.attr("href")))
                .containsExactly("저장소 상세(공개 화면) /repos/acme/turbo-lint", "GitHub https://github.com/acme/turbo-lint");
        assertThat(main.select("section > h2").eachText())
                .containsExactly("분류와 한 문장 설명 고치기", "저장소 이미지", "저장소 설명", "판 목록", "AI 호출 기록");
    }

    /** BE-153: 폼이 보내는 이름·주소와 채운 값. */
    @Test
    void A7_교정_폼은_보낸_이름과_주소와_값이_맞고_레포_설명이_없으면_없다() throws Exception {
        Element form = render("repo", "corrected").selectFirst("form.correction");
        assertThat(form.attr("method") + " " + form.attr("action"))
                .isEqualTo("post /admin/repos/acme/turbo-lint/correction");
        assertThat(form.select("button").stream().map(b -> b.text() + " " + b.attr("formaction")))
                .containsExactly("저장 ", "AI 값으로 되돌리기 /admin/repos/acme/turbo-lint/correction/reset");
        assertThat(form.select("select[name=category] option")).hasSize(8);
        assertThat(form.select("select[name=category] option[selected]").eachAttr("value"))
                .containsExactly("DEV_TOOLS");
        assertThat(form.selectFirst("textarea[name=summary]").wholeText())
                .isEqualTo("코드의 실수를 저장하기 전에 찾아 주는 <b>검사 도구</b>예요.");
        assertThat(form.select("p.hint").eachText()).containsExactly("AI 값: 개발 도구", "AI 값: 코드를 빠르게 검사하는 린터예요.");
        assertThat(form.select(".correction-error")).isEmpty();

        Element rejected = render("repo", "correction-error").selectFirst("form.correction");
        assertThat(rejected.select(".correction-error").text()).isEqualTo("한 문장 설명은 200자까지 적을 수 있어요.");
        assertThat(rejected.select("option[selected]").eachAttr("value")).containsExactly("AUTOMATION");
        assertThat(rejected.selectFirst("textarea").wholeText()).hasSize(201);

        assertThat(render("repo", "none").select("form.correction")).isEmpty();
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"described", "corrected", "correction-error"})
    void A7_교정은_링크_줄_바로_아래이고_칸마다_AI_값_버튼_상태_순서이며_안내는_폼_밖이다(String scenario) throws Exception {
        Element section = render("repo", scenario).selectFirst("main > p.repo-links + section");
        assertThat(section.children().stream().map(e -> e.tagName() + "." + e.className()))
                .containsExactly("h2.", "form.correction", "p.hint");
        assertThat(section.child(0).text()).isEqualTo("분류와 한 문장 설명 고치기");
        assertThat(section.child(2).text())
                .isEqualTo("고친 값은 AI가 저장소 설명을 다시 써도 그대로예요. 아카이브와 저장소 상세에 바로 보이고, 이미 보낸 메일은 바뀌지 않아요.");

        Element form = section.child(1);
        assertThat(form.children().stream().map(Element::className))
                .startsWith("correction__field", "correction__field", "actions")
                .hasSize(4);
        assertThat(form.child(0).children().stream().map(Element::tagName)).containsExactly("label", "select", "p");
        assertThat(form.child(0).selectFirst("p.hint").text()).isEqualTo("AI 값: 개발 도구");
        assertThat(form.child(1).child(1).attr("rows")).isEqualTo("3");
        assertThat(form.child(1).child(1).hasAttr("maxlength")).isFalse();
        assertThat(form.child(1).selectFirst("p.hint").text()).isEqualTo("AI 값: 코드를 빠르게 검사하는 린터예요.");
        assertThat(form.select("label").stream()
                        .map(l -> l.text() + " "
                                + form.getElementById(l.attr("for")).attr("name")))
                .containsExactly("분류 category", "한 문장 설명 summary");
        assertThat(form.child(3).hasClass("correction-status")).isTrue();
    }

    @Test
    void A7_교정_오류는_칸_바로_아래의_빨강_글자이고_칸과_이어지며_오류가_없으면_속성도_없다() throws Exception {
        Document rejected = render("repo", "correction-error");
        Element summary = rejected.selectFirst("form.correction textarea");
        Element error = summary.nextElementSibling();
        assertThat(error.text()).isEqualTo("한 문장 설명은 200자까지 적을 수 있어요.");
        assertThat(summary.attr("aria-describedby")).isNotEmpty().isEqualTo(error.id());
        assertThat(summary.attr("aria-invalid")).isEqualTo("true");
        assertThat(rejected.select("[id=" + error.id() + "]")).hasSize(1);
        assertThat(resolved(css(), ".correction-error", "color")).isEqualTo("#b91c1c");

        Element fine = render("repo", "corrected").selectFirst("form.correction textarea");
        assertThat(fine.hasAttr("aria-describedby")).isFalse();
        assertThat(fine.hasAttr("aria-invalid")).isFalse();
    }

    @Test
    void A7_교정_상태는_고쳤을_때만_초록_굵은_글자다() throws Exception {
        Element corrected = render("repo", "corrected").selectFirst(".correction-status");
        assertThat(corrected.text()).isEqualTo("운영자가 고친 값: 한 문장 설명(12/3)");
        assertThat(corrected.hasClass("is-corrected")).isTrue();
        for (String scenario : List.of("described", "correction-error")) {
            Element status = render("repo", scenario).selectFirst(".correction-status");
            assertThat(status.text()).isEqualTo("지금은 두 칸 모두 AI 값이에요.");
            assertThat(status.hasClass("is-corrected")).isFalse();
        }
        assertThat(resolved(css(), ".correction-status.is-corrected", "color")).isEqualTo("#14532d");
        assertThat(RenderedCss.declaration(css(), ".correction-status.is-corrected", "font-weight"))
                .isEqualTo("700");
    }

    /** Enter로 보내면 브라우저는 문서 순서로 첫 제출 버튼을 누른다. */
    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"described", "corrected", "correction-error"})
    void A7_교정_폼의_첫_제출_버튼은_채운_파랑_저장이고_주소를_바꾸지_않는다(String scenario) throws Exception {
        Element form = render("repo", scenario).selectFirst("form.correction");
        Element first = form.selectFirst("button:not([type=button]), input[type=submit], input[type=image]");
        assertThat(first.text()).isEqualTo("저장");
        assertThat(first.attr("type")).isEqualTo("submit");
        assertThat(first.hasAttr("formaction")).isFalse();
        assertThat(first.hasClass("primary")).isTrue();
        assertThat(form.select("button.primary")).hasSize(1);
        assertThat(resolved(css(), "button.primary", "background")).isEqualTo("#1d4ed8");
        assertThat(resolved(css(), "button.primary", "color")).isEqualTo("#ffffff");
    }

    @Test
    void A7_버튼은_02_6_5의_POST_폼이고_이미지가_보이면_hidden_true로_숨긴다() throws Exception {
        Document doc = render("repo", "described");
        assertThat(doc.select("main .actions form").stream().map(AdminRepoPagesTest::form))
                .containsExactly(
                        "post /admin/repos/acme/turbo-lint/description [] 저장소 설명 다시 만들기",
                        "post /admin/repos/acme/turbo-lint/image [hidden=true] 이미지 숨기기");
    }

    @Test
    void A7_숨긴_이미지는_hidden_false로_다시_보이고_미리_보기는_그대로_나온다() throws Exception {
        Document doc = render("repo", "hidden");
        assertThat(doc.select("main .actions form").stream().map(AdminRepoPagesTest::form))
                .containsExactly(
                        "post /admin/repos/byte/dance-ui/description [] 저장소 설명 다시 만들기",
                        "post /admin/repos/byte/dance-ui/image [hidden=false] 이미지 다시 보이기");
        assertThat(doc.select("img.repo-image").attr("src")).isEqualTo("/admin/repos/byte/dance-ui/image");
        assertThat(doc.select("img.repo-image + p.hint").text()).isEqualTo("숨김");
    }

    @Test
    void A7_이미지가_없으면_이미지_버튼과_미리_보기가_없고_설명이_없으면_빈_문구다() throws Exception {
        Document doc = render("repo", "none");
        assertThat(doc.select("main .actions form").stream().map(AdminRepoPagesTest::form))
                .containsExactly("post /admin/repos/edge/proxy/description [] 저장소 설명 다시 만들기");
        assertThat(doc.select("img")).isEmpty();
        assertThat(doc.select("section > h2").eachText()).containsExactly("저장소 설명", "판 목록", "AI 호출 기록");
        assertThat(texts(doc, "p.empty")).containsExactly("아직 저장소 설명이 없어요.", "판이 없어요.");
        assertThat(doc.select("table.description, table.versions")).isEmpty();
        assertThat(doc.select("table.calls tbody tr.call")).hasSize(1);
    }

    @Test
    void A7_현재_레포_설명_칸이_모두_나온다() throws Exception {
        Document doc = render("repo", "described");
        assertThat(texts(doc, "table.description th[scope=row]"))
                .containsExactly("분류", "한 문장", "주요 기능", "무엇", "어떻게", "흐름", "누구");
        List<Element> cells = doc.select("table.description td");
        assertThat(cells.get(0).text()).isEqualTo("개발 도구");
        assertThat(cells.get(1).text()).isEqualTo("코드를 빠르게 검사하는 린터예요.");
        assertThat(cells.get(2).select("li").eachText()).containsExactly("여러 언어 검사", "자동 고침", "플러그인");
        assertThat(cells.get(5).select("ol > li").eachText())
                .containsExactly("읽기 — 파일을 읽어요", "검사 — 규칙을 적용해요", "고치기 — 결과를 써요");
        assertThat(cells.get(5).select("ul")).isEmpty();
        assertThat(cells.get(6).select("li").eachText()).containsExactly("큰 코드베이스를 빠르게 검사하고 싶은 개발자에게 맞아요.");
    }

    @Test
    void A7_판_목록은_날짜_종류_변경_한_줄이고_현재_판만_표시가_다르다() throws Exception {
        Document doc = render("repo", "described");
        assertThat(texts(doc, "table.versions thead th")).containsExactly("날짜", "종류", "변경 한 줄");
        List<Element> rows = doc.select("table.versions tbody tr");
        assertThat(rows.stream().map(r -> cellsJoined(r)))
                .containsExactly("12/2|관리자 다시 만들기|설치 방법이 추가됐어요", "11/20|고쳐 쓰기|플러그인 기능이 추가됐어요", "11/3|새로 만들기|");
        assertThat(rows.stream().map(r -> r.hasClass("is-current"))).containsExactly(true, false, false);
    }

    @Test
    void A7_호출_기록은_칸마다_값이고_행마다_details_안_pre에_AI_원본_출력이다() throws Exception {
        Document doc = render("repo", "described");
        assertThat(texts(doc, "table.calls thead th"))
                .containsExactly("날짜", "종류", "상태", "모델", "판단 결과와 이유", "비용", "실패 이유");
        List<Element> calls = doc.select("table.calls tbody tr.call");
        assertThat(calls.stream().map(r -> cellsJoined(r)))
                .containsExactly(
                        "12/2|관리자 다시 만들기|성공|claude-opus-5-6||$0.08|",
                        "11/28|고쳐 쓸지 판단|성공|claude-opus-5-6|영향 없음: 배지와 버전 숫자만 바뀌었어요|$0.01|",
                        "11/25|고쳐 쓰기|실패||||호출 실패: Read timed out",
                        "11/24|고쳐 쓰기|한도로 미룸||||");
        List<Element> details = doc.select("table.calls tbody tr.repo-detail td[colspan=7] > details");
        assertThat(details).hasSize(4);
        assertThat(details)
                .allSatisfy(d -> assertThat(d.selectFirst("summary").text()).isEqualTo("AI 원본 출력"));
        assertThat(details.get(0).selectFirst("pre").wholeText())
                .isEqualTo("{\n  \"summary\": \"코드를 빠르게 검사하는 린터예요.\"\n}");
        assertThat(details.get(2).selectFirst("pre").text()).isEqualTo("(기록 없음)");
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"described", "hidden", "none", "corrected", "correction-error"})
    void A7_칸_값에_종류_상태_enum_이름이_나오지_않고_흐름은_번호로_시작하지_않는다(String scenario) throws Exception {
        Document doc = render("repo", scenario);
        List<String> values = doc.select("main td, main li").stream()
                .map(Element::ownText)
                .map(String::strip)
                .toList();
        assertThat(values)
                .doesNotContainAnyElementsOf(
                        List.of("NEW", "JUDGE", "REWRITE", "ADMIN", "OK", "FAILED", "SKIPPED_COST"));
        assertThat(doc.select("table.description ol > li").eachText())
                .allSatisfy(line -> assertThat(line).doesNotContainPattern("^\\d+\\. "));
    }

    @Test
    void A7_이미지_미리_보기는_폭_320px이다() throws Exception {
        String css = RenderedCss.linked(mvc, html("repo", "described"), r -> admin(r, "localhost:19090"));
        assertThat(RenderedCss.declaration(css, ".repo-image", "width")).isEqualTo("320px");
    }
}
