package com.gitjoop.web.rules;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BiFunction;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * 웹 템플릿·CSS 검사 (06-code-rules.md §2.1, §4: FS-1, FS-3, FS-4, FS-5, FS-7, W-1, W-2, W-3, W-5). 실제 파일은 위반이 0이고, 규칙마다
 * 일부러 어긴 예시가 그 규칙의 메시지로 실패한다(06 §6-3).
 */
class TemplateRulesTest {

    static List<String> overTemplates(BiFunction<String, String, List<String>> rule) {
        List<String> out = new ArrayList<>();
        for (String path : TemplateRules.templates()) {
            out.addAll(rule.apply(path, TemplateRules.template(path)));
        }
        return out;
    }

    static List<String> overStylesheets(BiFunction<String, String, List<String>> rule) {
        List<String> out = new ArrayList<>();
        for (String path : TemplateRules.stylesheets()) {
            out.addAll(rule.apply(path, TemplateRules.stylesheet(path)));
        }
        return out;
    }

    @Test
    void 검사_대상_파일이_있다() {
        assertThat(TemplateRules.templates())
                .contains("pages/home.html", "admin/fragments.html", "fragments/card.html");
        assertThat(TemplateRules.stylesheets())
                .contains("base.css", "site.css", "admin/admin.css", "admin/admin-tokens.css");
    }

    @Test
    void FS_1_템플릿_식에_판정_계산이_없고_th_with가_없다() {
        assertThat(overTemplates(TemplateRules::fs1)).isEmpty();
        assertThat(overTemplates((p, c) -> c.contains("th:with") ? List.of(p) : List.of()))
                .isEmpty();
    }

    @Test
    void FS_3_템플릿은_네_폴더에_있고_페이지는_공통_조각을_쓴다() {
        assertThat(overTemplates(TemplateRules::fs3)).isEmpty();
    }

    @Test
    void FS_4_조각은_조각_파일에만_있고_부품_클래스는_그_부품_조각에만_있다() {
        assertThat(overTemplates(TemplateRules::fs4)).isEmpty();
    }

    @Test
    void FS_5_style_속성_id_선택자_important가_없고_base_css와_site_css가_나뉜다() {
        assertThat(overTemplates(TemplateRules::fs5Template)).isEmpty();
        assertThat(overStylesheets(TemplateRules::fs5Css)).isEmpty();
    }

    @Test
    void FS_5_공통_head는_base_css_다음에_site_css를_부른다() {
        String head = TemplateRules.withoutComments(TemplateRules.template(TemplateRules.HEAD));
        int base = head.indexOf("th:href=\"@{/base.css}\"");
        int site = head.indexOf("th:href=\"@{/site.css}\"");
        assertThat(base).isNotNegative();
        assertThat(site).isGreaterThan(base);
    }

    @Test
    void FS_7_인라인_스크립트와_on_속성이_없다() {
        assertThat(overTemplates(TemplateRules::fs7)).isEmpty();
    }

    @Test
    void W_1_템플릿과_CSS가_바깥_주소에서_불러오지_않는다() {
        assertThat(overTemplates(TemplateRules::w1Template)).isEmpty();
        assertThat(overStylesheets(TemplateRules::w1Css)).isEmpty();
    }

    @Test
    void W_2_th_utext가_없다() {
        assertThat(overTemplates(TemplateRules::w2)).isEmpty();
    }

    @Test
    void W_3_토큰_파일_밖에_색_값이_없고_토큰_파일은_root_변수_선언만_있다() {
        assertThat(overTemplates(TemplateRules::w3Template)).isEmpty();
        assertThat(overStylesheets(TemplateRules::w3Css)).isEmpty();
        assertThat(TemplateRules.rules(TemplateRules.stylesheet(TemplateRules.TOKEN_FILE)))
                .singleElement()
                .satisfies(r -> assertThat(r.selector()).isEqualTo(":root"));
    }

    @Test
    void W_5_브랜드_그림_주소는_두더지_로고_head_조각에만_있다() {
        assertThat(overTemplates(TemplateRules::w5)).isEmpty();
        assertThat(TemplateRules.templates()).containsAll(TemplateRules.BRAND_FRAGMENTS);
    }

    @Test
    void W_3_관리_head는_admin_tokens_css_다음에_admin_css를_부른다() {
        String head = TemplateRules.withoutComments(TemplateRules.template(TemplateRules.ADMIN_FRAGMENTS));
        int tokens = head.indexOf("th:href=\"@{/admin/admin-tokens.css}\"");
        int admin = head.indexOf("th:href=\"@{/admin/admin.css}\"");
        assertThat(tokens).isNotNegative();
        assertThat(admin).isGreaterThan(tokens);
    }

    /** 규칙마다 일부러 어긴 예시가 그 규칙의 메시지로 실패한다 (06 §6-3). */
    @Nested
    class 어긴_예시 {

        static void failsWith(List<String> violations, String message) {
            assertThat(violations).isNotEmpty().allSatisfy(v -> assertThat(v).startsWith(message));
        }

        @ParameterizedTest
        @ValueSource(
                strings = {
                    "<td th:with=\"c=${theme.light}\">",
                    "<p th:if=\"${errors.contains(T(com.gitjoop.core.view.SubscribeError).INVALID_EMAIL)}\">",
                    "<p th:text=\"${@clock.instant()}\">",
                    "<p th:if=\"${form != null and form.consent}\">",
                    "<p th:if=\"${!input.a or input.b}\">",
                    "<p th:if=\"${card.kind.name() == 'FULL'}\">",
                    "<p th:if=\"${digest.totalCount == 0}\">",
                    "<p th:if=\"${digestStandalone == true}\">",
                    "<p th:text=\"${a == null ? 'x' : (b == null ? 'y' : 'z')}\">",
                    "<p th:if=\"${!runs.rows.?[running].isEmpty()}\">",
                    "<p th:text=\"${#strings.toLowerCase(card.trend)}\">",
                    "<p th:unless=\"${row.alerts.isEmpty()}\">",
                    "<p th:text=\"${digest.totalCount - 1}\">",
                    "<p th:attr=\"aria-invalid=${a == 'x'} ? 'true' : null\">",
                    "<p th:text=\"${a} ? 'x' : (${b} ? 'y' : 'z')\">",
                    "[# th:if=\"${kind == 'FULL'}\"]x[/]",
                    "<p th:if='${a and b}'>",
                    "<p th:if=${a.b.isEmpty()}>",
                    "<div th:replace=\"~{fragments/card :: full-card(${a} == 'b')}\"></div>",
                    "<div th:replace=\"~{fragments/card :: full-card(${a} and ${b})}\"></div>",
                    "<a th:href=\"@{/archive(page=${a.page} - 1)}\">",
                    "<p th:if=\"${a instanceof b}\">",
                    "<p th:if=\"${a.name matches 'x'}\">",
                    "<p th:text=\"${a.count + 1}\">",
                    "<p th:text=\"${a['x' + b]}\">",
                    "<p th:switch=\"${span.kind + ''}\"><strong th:case=\"BOLD\">x</strong></p>",
                    "<strong th:case=\"BOLD\">x</strong>",
                    "<p th:text=\"${span.kind + ''}\">",
                    "<p th:text=\"${'' + span.kind}\">",
                    "<p th:text=\"|${span.kind}|\">",
                    "<p th:if=\"${card.detailView != null ? true : card.detail != null}\">",
                    "<p th:if=\"${a ? b : false}\">",
                    "<p th:if=\"${a ? false : true}\">",
                    "<p th:text=\"${a} + ''\">",
                    "<p th:if=\"${a} ? true : ${b}\">",
                    "<p th:if=\"${a} ? ${true} : ${b}\">",
                    "<p th:if=\"${a} ? ${b} : *{(false)}\">",
                    "<p th:text=\"${S + 1}\">",
                    "<p th:if=\"${a ? 'false' : b}\">",
                    "<p th:unless=\"${a ? 'true' : b}\">",
                    "<p th:unless=\"${a ? b : 'true'}\">",
                    "<p th:if=\"${a} ? 'false' : ${b}\">",
                    "<p data-th-unless=\"${a ? 'false' : b}\">",
                    "<p th:if=\"${a ? 'False' : b}\">",
                    "<p th:if=\"${a ? b : 'FALSE'}\">",
                    "<p th:unless=\"${a ? b : ' true '}\">",
                    "<p th:if=\"${a} ? |false| : ${b}\">",
                    "<p th:unless=\"${a} ? ${b} : |True|\">",
                    "<p th:if=\"${a} ? |${false}| : ${b}\">",
                    "<p th:unless=\"${a} ? ${b} : | ${true} |\">",
                    "<p th:if=\"${a ? 'off' : b}\">",
                    "<p th:if=\"${a ? 'x' : b}\">",
                    "<p th:if=\"${a ? 0 : b}\">",
                    "<p th:unless=\"${a ? b : c}\">",
                    "<p th:if=\"${a != null ? a.ok : b}\">",
                    "<p th:if=\"${a ?: b}\">",
                    "<p th:unless=\"${a ?: false}\">",
                    "<p th:if=\"${a != null ? b : c}\">",
                    "<p th:if=\"${a} ? ${b} : ${c}\">",
                    "<p th:if=\"${a} ?: ${b}\">",
                    "<p th:if=\"|x${a ? b : c}|\">",
                    "<p th:unless=\"${a ? ' True ' : b}\">",
                    "<p th:if=\"${a ? |false| : b}\">",
                    "<p th:unless=\"${a ? 'a?b' : 'c:d'}\">",
                    "<p th:if=\"*{a ?: b}\">",
                    "[# th:if=\"${a ? b : c}\"]x[/]",
                    "<p data-th-unless=\"${a ?: b}\">",
                    "<style th:inline=\"css\">a { b: [(${#strings.trim(theme.fontWeb)})]; }</style>"
                })
        void FS_1(String template) {
            failsWith(TemplateRules.fs1("pages/example.html", template), "[FS-1] ");
        }

        @Test
        void FS_1_메시지에_발견한_식과_이유가_나온다() {
            assertThat(TemplateRules.fs1(
                            "pages/example.html",
                            "<p th:switch=\"${span.kind + ''}\"><strong th:case=\"BOLD\">x</strong></p>"))
                    .containsExactly(
                            ExpressionRule.message("pages/example.html: th:switch=\"${span.kind + ''}\"", "th:switch"),
                            ExpressionRule.message("pages/example.html: th:case=\"BOLD\"", "th:case"));
            assertThat(TemplateRules.fs1("pages/example.html", "<p th:text=\"${span.kind + ''}\">"))
                    .singleElement()
                    .asString()
                    .contains("${span.kind + ''}", "빈 글자 잇기");
            assertThat(TemplateRules.fs1("pages/example.html", "<p th:text=\"|${span.kind}|\">"))
                    .singleElement()
                    .asString()
                    .contains("|${span.kind}|", "빈 글자 치환");
            assertThat(TemplateRules.fs1("pages/example.html", "<p th:if=\"${a ? b : false}\">"))
                    .singleElement()
                    .asString()
                    .contains("${a ? b : false}", "true·false가 있는 3항");
            assertThat(TemplateRules.fs1("pages/example.html", "<p th:if=\"${a ? 'off' : b}\">"))
                    .containsExactly(ExpressionRule.message(
                            "pages/example.html: th:if=\"${a ? 'off' : b}\"", "th:if·th:unless 안의 3항·?:"));
            assertThat(TemplateRules.fs1("pages/example.html", "<p th:unless=\"${a ?: false}\">"))
                    .singleElement()
                    .asString()
                    .contains("${a ?: false}", "th:if·th:unless 안의 3항·?:");
        }

        @Test
        void FS_1_허용하는_식은_통과한다() {
            String ok = "<p th:if=\"${card.hook != null}\" th:text=\"${card.hook ?: 'x'}\""
                    + " th:classappend=\"${row.running} ? 'is-running'\""
                    + " th:attr=\"aria-invalid=${form.emailError} ? 'true' : null\""
                    + " th:style=\"|color:${theme.light[card.trendToken]};margin:${card.hook != null ? '0' : '10px'}|\""
                    + " th:href=\"@{${run.summary.url} + '/preview-mail'}\">"
                    + "<p th:if=\"${!#lists.isEmpty(digest.top10)}\" th:each=\"card : ${digest.top10}\""
                    + " th:text=\"|★ ${card.totalStars}${card.ageLabel != null ? ' · ' + card.ageLabel : ''}|\">"
                    + "<div th:replace=\"~{fragments/card :: full-card(${card})}\"></div>[[${site.name}]]"
                    + "<p th:if='${card.full}'></p><a th:href=\"@{/archive/{date}(date=${digest.date})}\"></a>"
                    + "<p th:text=\"${' · ' + s.title}\" th:href=\"|#${s.anchorId}|\">"
                    + "<span th:text=\"|${s.number}.|\"></span><p th:text=\"${x != null ? '보기' : '없음'}\">"
                    + "<p th:text=\"|${x} ${y}|\"></p><p th:text=\"${E + 'x'}\"></p>"
                    + "<p th:attr=\"aria-invalid=${e} ? 'true' : null\"></p>"
                    + "<p th:text=\"${a ? 'true' : 'false'}\"></p><p th:if=\"${label == null}\"></p>"
                    + "<p th:if=\"${card.hasDetail}\"></p><p th:unless=\"${!x}\"></p>"
                    + "<p th:if=\"${x != null}\"></p><p th:if=\"${!#lists.isEmpty(rows)}\"></p>"
                    + "<p th:text=\"${x ?: '없음'}\"></p><p th:if=\"${'a?b' + x}\"></p>"
                    + "<p th:value=\"${a ? 'False' : b}\"></p><p th:text=\"${a} ? |false| : ${b}\"></p>";
            assertThat(TemplateRules.fs1("pages/example.html", ok)).isEmpty();
        }

        @Test
        void FS_3() {
            failsWith(TemplateRules.fs3("other/page.html", "<p>x</p>"), TemplateRules.FS3);
            failsWith(
                    TemplateRules.fs3("pages/x.html", "<head th:replace=\"~{fragments/head :: head}\"></head>"),
                    TemplateRules.FS3);
            failsWith(
                    TemplateRules.fs3("admin/x.html", "<header th:replace=\"~{admin/fragments :: top}\">"),
                    TemplateRules.FS3);
            failsWith(TemplateRules.fs3("fragments/x.html", "<style>a{}</style>"), TemplateRules.FS3);
        }

        @Test
        void FS_3_머리_호출은_여섯_글자만_받는다() {
            String rest = "<head th:replace=\"~{fragments/head :: head}\"></head>"
                    + "<footer th:replace=\"~{fragments/footer :: footer}\"></footer>";
            failsWith(TemplateRules.fs3("pages/x.html", rest), TemplateRules.FS3);
            for (String bad : List.of(
                    "~{fragments/header :: header2}",
                    "~{fragments/header :: header(reposCurrent=${x})}",
                    "~{fragments/header :: header(otherCurrent=true)}",
                    "~{fragments/header :: header(burrow=${x})}",
                    "~{fragments/header :: header(burrow=true, datesCurrent=true)}")) {
                failsWith(
                        TemplateRules.fs3("pages/x.html", rest + "<header th:replace=\"" + bad + "\"></header>"),
                        TemplateRules.FS3);
            }
            for (String call : TemplateRules.HEADER_CALLS) {
                String body = call.contains("burrow=true") ? "<body class=\"burrow burrow--x\">" : "<body>";
                assertThat(TemplateRules.fs3(
                                "pages/x.html", body + rest + "<header th:replace=\"" + call + "\"></header>"))
                        .as(call)
                        .isEmpty();
            }
        }

        @Test
        void FS_3_머리_인자_burrow와_body_클래스는_함께만_쓴다() {
            String rest = "<footer th:replace=\"~{fragments/footer :: footer}\"></footer>";
            String head = "<head th:replace=\"~{fragments/head :: head}\"></head>";
            String burrow = "<header th:replace=\"~{fragments/header :: header(burrow=true)}\"></header>";
            String plain = "<header th:replace=\"~{fragments/header :: header}\"></header>";
            failsWith(TemplateRules.fs3("pages/x.html", head + "<body>" + burrow + rest), TemplateRules.FS3);
            failsWith(
                    TemplateRules.fs3("pages/x.html", head + "<body class=\"burrow--home\">" + burrow + rest),
                    TemplateRules.FS3);
            failsWith(
                    TemplateRules.fs3("pages/x.html", head + "<body class=\"burrow\">" + plain + rest),
                    TemplateRules.FS3);
        }

        @Test
        void FS_4() {
            failsWith(
                    TemplateRules.fs4(
                            "pages/archive-detail.html", "<section th:fragment=\"digest(digest)\"></section>"),
                    TemplateRules.FS4);
            failsWith(TemplateRules.fs4("pages/repo.html", "<article class=\"card\"></article>"), TemplateRules.FS4);
            failsWith(
                    TemplateRules.fs4("pages/repo.html", "<article th:class=\"'card'\"></article>"), TemplateRules.FS4);
            failsWith(
                    TemplateRules.fs4("pages/repo.html", "<p th:classappend=\"${a.b} ? 'rank-chip'\"></p>"),
                    TemplateRules.FS4);
            failsWith(TemplateRules.fs4("pages/repo.html", "<p th:classappend=\"card\"></p>"), TemplateRules.FS4);
            failsWith(
                    TemplateRules.fs4(
                            "pages/archive-list.html",
                            "<span class=\"rank-chip rank-chip--lead\"><span class=\"rank-chip__num num\">1</span>"
                                    + "<span class=\"rank-chip__unit\">위</span></span>"),
                    TemplateRules.FS4);
            failsWith(
                    TemplateRules.fs4(
                            "pages/archive-list.html",
                            "<span class=\"mascot\"><img class=\"mascot__img\" src=\"/brand/svg/mole-face-basic.svg\""
                                    + " alt=\"\" width=\"88\" height=\"88\"></span>"),
                    TemplateRules.FS4);
            failsWith(
                    TemplateRules.fs4("pages/repo.html", "<form data-th-class=\"'subscribe-form'\"></form>"),
                    TemplateRules.FS4);
            assertThat(TemplateRules.fs4("pages/repo.html", "<p th:classappend=\"${card.full} ? 'is-running'\"></p>"))
                    .isEmpty();
        }

        @Test
        void FS_5() {
            failsWith(TemplateRules.fs5Template("pages/x.html", "<p style=\"margin:0\">"), TemplateRules.FS5);
            failsWith(TemplateRules.fs5Template("pages/x.html", "<p th:style=\"|margin:0|\">"), TemplateRules.FS5);
            failsWith(TemplateRules.fs5Css("site.css", "#main .card { margin: 0; }"), TemplateRules.FS5);
            failsWith(TemplateRules.fs5Css("site.css", ".card { margin: 0 !important; }"), TemplateRules.FS5);
            failsWith(TemplateRules.fs5Css("base.css", "body .card { margin: 0; }"), TemplateRules.FS5_SPLIT);
            failsWith(
                    TemplateRules.fs5Css("base.css", "@media (min-width: 40em) { .page { padding: 0; } }"),
                    TemplateRules.FS5_SPLIT);
            failsWith(TemplateRules.fs5Css("site.css", "h1 { margin: 0; }"), TemplateRules.FS5_SPLIT);
            failsWith(TemplateRules.fs5Css("site.css", ":root { --radius: 4px; }"), TemplateRules.FS5_SPLIT);
            failsWith(
                    TemplateRules.fs5Css("site.css", "@supports (display: grid) { #main .card { margin: 0; } }"),
                    TemplateRules.FS5);
            failsWith(
                    TemplateRules.fs5Css("base.css", "@layer base { .page { padding: 0; } }"), TemplateRules.FS5_SPLIT);
            failsWith(
                    TemplateRules.fs5Css("site.css", "@container (min-width: 1px) { h1 { margin: 0; } }"),
                    TemplateRules.FS5_SPLIT);
            assertThat(TemplateRules.fs5Css("site.css", "@layer a, b;\n.card { margin: 0; }"))
                    .isEmpty();
        }

        @Test
        void FS_7() {
            failsWith(TemplateRules.fs7("pages/x.html", "<script>alert(1)</script>"), TemplateRules.FS7);
            failsWith(TemplateRules.fs7("pages/x.html", "<button onclick=\"go()\">x</button>"), TemplateRules.FS7);
            failsWith(TemplateRules.fs7("pages/x.html", "<a href=\"javascript:go()\">x</a>"), TemplateRules.FS7);
            failsWith(TemplateRules.fs7("pages/x.html", "<script src=\"/js/a.js\"></script>"), TemplateRules.FS7);
            failsWith(TemplateRules.fs7("pages/x.html", "<script th:src=\"@{/js/a.js}\"></script>"), TemplateRules.FS7);
            failsWith(TemplateRules.fs7("pages/x.html", "<script src=\"/a.js\" defer></script>"), TemplateRules.FS7);
            failsWith(
                    TemplateRules.fs7("pages/x.html", "<script th:src=\"@{/static/a.js}\" defer></script>"),
                    TemplateRules.FS7);
            failsWith(TemplateRules.fs7("pages/x.html", "<script defer></script>"), TemplateRules.FS7);
            assertThat(TemplateRules.fs7("pages/x.html", "<script th:src=\"@{/js/archive.js}\" defer></script>"))
                    .isEmpty();
            assertThat(TemplateRules.fs7("pages/x.html", "<script src=\"/js/archive.js\" type=\"module\"></script>"))
                    .isEmpty();
        }

        @Test
        void W_1() {
            failsWith(
                    TemplateRules.w1Template(
                            "fragments/head.html", "<link rel=\"stylesheet\" href=\"https://cdn.x/a.css\">"),
                    TemplateRules.W1);
            failsWith(
                    TemplateRules.w1Template("pages/x.html", "<script src=\"//cdn.x/a.js\"></script>"),
                    TemplateRules.W1);
            failsWith(
                    TemplateRules.w1Template("pages/x.html", "<img th:src=\"@{https://x/a.png}\" alt=\"\">"),
                    TemplateRules.W1);
            failsWith(TemplateRules.w1Css("site.css", "@import url(\"https://fonts.x/a.css\");"), TemplateRules.W1);
            failsWith(TemplateRules.w1Css("site.css", ".a { background: url(//x/a.png); }"), TemplateRules.W1);
            assertThat(TemplateRules.w1Template("pages/x.html", "<a href=\"https://github.com/a/b\">GitHub</a>"))
                    .isEmpty();
        }

        @Test
        void W_2() {
            failsWith(TemplateRules.w2("pages/x.html", "<p th:utext=\"${card.reason}\"></p>"), TemplateRules.W2);
        }

        @ParameterizedTest
        @ValueSource(
                strings = {
                    "<p th:utext=\"${x}\"></p>",
                    "<p>[(${x})]</p>",
                    "<div class=\"a\">[(${card.reason})]</div>",
                    "<script th:inline=\"javascript\">var a = [(${x})];</script>",
                    "<style th:inline=\"css\">a {}</style><div>[(${x})]</div>",
                    "<style>:root { --a: [(${x})]; }</style>"
                })
        void W_2_이스케이프하지_않는_식(String template) {
            assertThat(TemplateRules.w2("pages/x.html", template))
                    .isNotEmpty()
                    .allSatisfy(v -> assertThat(v).startsWith(TemplateRules.W2).contains("pages/x.html"));
        }

        @Test
        void W_2_style_th_inline_css_안의_식과_이스케이프하는_식은_통과한다() {
            assertThat(TemplateRules.w2(
                            "pages/x.html",
                            "<style th:inline=\"css\">\n  body { font-family: [(${theme.webFace})]; }\n</style>"
                                    + "<p>[[${x}]]</p><p th:text=\"${x}\">x</p>"))
                    .isEmpty();
        }

        /** FE-024: 예외 요소는 속성으로 고르고, 빼는 주석은 파서 주석뿐이다(06 W-2). */
        @ParameterizedTest
        @ValueSource(
                strings = {
                    "<style title=\"th:inline='css'\">[(${x})]</style>",
                    "<!--/*/ <p>[(${x})]</p> /*/-->",
                    "<!--/*/ <p th:utext=\"${x}\"></p> /*/-->",
                    "<!-- <p>[(${x})]</p> -->",
                    "<style data-th-inline=\"text\">[(${x})]</style>"
                })
        void W_2_예외_속성이_아닌_style과_파서_주석이_아닌_주석_안의_식(String template) {
            failsWith(TemplateRules.w2("pages/x.html", template), TemplateRules.W2);
        }

        @Test
        void W_2_data_th_inline_css_안의_식과_파서_주석_안의_식은_통과한다() {
            assertThat(TemplateRules.w2(
                            "pages/x.html", "<style data-th-inline=\"css\">a { b: [(${theme.webFace})]; }</style>"))
                    .isEmpty();
            assertThat(TemplateRules.w2(
                            "pages/x.html", "<!--/* [(${x})] */--><p>a</p><!--/* <p th:utext=\"${x}\"></p> */-->"))
                    .isEmpty();
        }

        /** FE-025: 내용 요소는 자기 닫기를 쓰지 않는다(06 W-2). */
        @ParameterizedTest
        @ValueSource(
                strings = {
                    "<style th:inline=\"css\"/>[(${x})]</style>",
                    "<style th:inline=\"css\" />",
                    "<script th:src=\"@{/js/archive.js}\"/>",
                    "<title th:text=\"${t}\"/>"
                })
        void W_2_내용_요소를_자기_닫기로_쓰면_실패한다(String template) {
            assertThat(TemplateRules.w2("pages/x.html", template))
                    .contains(TemplateRules.W2 + " 위치: pages/x.html (<style>·<script>·<textarea>·<title>은 />로 닫지 않습니다)")
                    .allSatisfy(v -> assertThat(v).startsWith(TemplateRules.W2));
        }

        @Test
        void W_2_th_block_자기_닫기와_여닫는_내용_요소는_통과한다() {
            assertThat(TemplateRules.w2(
                            "pages/x.html",
                            "<th:block th:replace=\"~{x}\"/><img src=\"/a.png\" alt=\"\"/>"
                                    + "<script th:src=\"@{/js/archive.js}\" defer></script><title th:text=\"${t}\">t</title>"
                                    + "<textarea name=\"a\"></textarea>"))
                    .isEmpty();
        }

        @Test
        void FS_1_프로토타입_전용_주석_안의_식도_보고_파서_주석_안의_식은_보지_않는다() {
            failsWith(TemplateRules.fs1("pages/x.html", "<!--/*/ <p th:if=\"${a == b}\"></p> /*/-->"), "[FS-1] ");
            assertThat(TemplateRules.fs1("pages/x.html", "<!--/* <p th:if=\"${a == b}\"></p> */-->"))
                    .isEmpty();
        }

        /** FE-029: 페이지 템플릿이 그림 주소를 직접 쓰면 실패하고, 조각에 자리 이름만 넘기면 통과한다(06 W-5 ①). */
        @Test
        void W_5() {
            failsWith(
                    TemplateRules.w5(
                            "pages/home.html",
                            "<span class=\"x\"><img th:src=\"@{/brand/svg/mole-02-excited.svg}\" alt=\"\"></span>"),
                    TemplateRules.W5);
            failsWith(
                    TemplateRules.w5("fragments/card.html", "<img th:src=\"@{|/brand/png/${file}.png|}\" alt=\"\">"),
                    TemplateRules.W5);
            failsWith(TemplateRules.w5("pages/x.html", "<img th:src=\"${'/brand/' + x}\" alt=\"\">"), TemplateRules.W5);
            assertThat(TemplateRules.w5(
                            "pages/home.html",
                            "<span th:replace=\"~{fragments/mascot :: face('mole-02-excited')}\"></span>"))
                    .isEmpty();
            assertThat(TemplateRules.w5(
                            "fragments/mascot.html", "<img th:src=\"@{|/brand/svg/${file}.svg|}\" alt=\"\">"))
                    .isEmpty();
            String source = "<picture><source th:srcset=\"@{/brand/svg/scene-strip-desktop.svg}\"></picture>";
            failsWith(TemplateRules.w5("pages/home.html", source), TemplateRules.W5);
            assertThat(TemplateRules.w5("fragments/scene.html", source)).isEmpty();
        }

        @Test
        void W_3() {
            failsWith(TemplateRules.w3Css("admin/admin.css", ".env-band { color: #ffffff; }"), TemplateRules.W3);
            failsWith(TemplateRules.w3Css("site.css", ".a { background: rgb(0, 0, 0); }"), TemplateRules.W3);
            failsWith(TemplateRules.w3Css("site.css", ".a { color: white; }"), TemplateRules.W3);
            failsWith(TemplateRules.w3Template("pages/x.html", "<span class=\"a\">#b91c1c</span>"), TemplateRules.W3);
            failsWith(
                    TemplateRules.w3Css(
                            TemplateRules.TOKEN_FILE, ":root { --admin-bg: #fff; } .a { color: var(--admin-bg); }"),
                    TemplateRules.W3);
            failsWith(TemplateRules.w3Css(TemplateRules.TOKEN_FILE, ":root { color: #fff; }"), TemplateRules.W3);
            assertThat(TemplateRules.w3Css(TemplateRules.TOKEN_FILE, ":root { --admin-bg: #ffffff; }"))
                    .isEmpty();
        }

        @ParameterizedTest
        @ValueSource(
                strings = {
                    "box-shadow: 0 4px 12px color-mix(in srgb, var(--accent) 28%, transparent)",
                    "background: linear-gradient(var(--sky-top), var(--sky-mid) 45%, var(--sky-low) 72%)",
                    "background: radial-gradient(circle at 4% 6%, color-mix(in srgb, var(--ink) 45%, transparent) 1px,"
                            + " transparent 1px)"
                })
        void W_3_옅은_토큰_색과_토큰_그라데이션은_통과한다(String declaration) {
            assertThat(TemplateRules.w3Css("site.css", ".a { " + declaration + "; }"))
                    .isEmpty();
        }

        @ParameterizedTest
        @ValueSource(
                strings = {
                    "box-shadow: 0 0 1px color-mix(in srgb, white 45%, transparent)",
                    "box-shadow: 0 0 1px color-mix(in srgb, #000 45%, transparent)",
                    "box-shadow: 0 0 1px color-mix(in srgb, var(--ink) 45%, white)",
                    "box-shadow: 0 0 1px color-mix(in oklab, var(--ink) 45%, transparent)",
                    "--x: color-mix(in srgb, var(--ink) 45%, white)",
                    "background-image: linear-gradient(white, var(--sky-low))",
                    "background: radial-gradient(circle at 4% 6%, white 1px, transparent 1px)"
                })
        void W_3_다른_모양의_color_mix와_이름_색_그라데이션은_실패한다(String declaration) {
            failsWith(TemplateRules.w3Css("site.css", ".a { " + declaration + "; }"), TemplateRules.W3);
        }

        @ParameterizedTest
        @ValueSource(
                strings = {
                    ".card { box-shadow: 0 1px 2px var(--shadow); }",
                    ".burrow .site-nav .button--small { box-shadow: 0 1px 2px var(--shadow); }",
                    ".home-board, .card { box-shadow: 0 1px 2px var(--shadow); }",
                    ".home-board { text-shadow: 0 1px 2px var(--shadow); }",
                    ".home-board { filter: drop-shadow(0 1px 2px var(--shadow)); }",
                    "@media (prefers-color-scheme: dark) { .home-board { box-shadow: 0 1px 2px var(--shadow); } }",
                    ".home-close { background: linear-gradient(var(--sky-top), var(--sky-low)); }",
                    "@media (min-width: 40em) { .a { background: radial-gradient(var(--ink), transparent); } }"
                })
        void 정한_곳_밖의_그림자와_그라데이션은_실패한다(String css) {
            failsWith(CssColorRules.misplacedDecorations(css), CssColorRules.DECORATION);
        }

        @ParameterizedTest
        @ValueSource(
                strings = {
                    ".home-board { box-shadow: 0 1px 2px var(--shadow); }",
                    ".home-board { box-shadow: 0 1px 2px var(--shadow); }"
                            + "@media (prefers-color-scheme: dark) { .burrow .subscribe-form .button { box-shadow: none; } }",
                    ".home-board { box-shadow: 0 1px 2px var(--shadow); } .home-board { box-shadow: none; }",
                    ".home-board { box-shadow: 0 1px 2px var(--shadow); }"
                            + "@media (min-width: 40em) and (prefers-color-scheme: dark) { .home-board { box-shadow: none; } }",
                    "@media (prefers-color-scheme: dark) { .home-board { box-shadow: none; } }"
                            + ".home-board { box-shadow: 0 1px 2px var(--shadow); }"
                })
        void 어두운_화면에서_끄지_않은_그림자는_실패한다(String css) {
            failsWith(CssColorRules.misplacedDecorations(css), CssColorRules.DECORATION);
        }

        @Test
        void 정한_곳의_그림자와_그라데이션은_통과한다() {
            assertThat(CssColorRules.misplacedDecorations(".home-board { box-shadow: 0 1px 2px var(--shadow); }"
                            + ".home-hero::before { background: linear-gradient(var(--sky-top), var(--sky-low)); }"
                            + "@media (prefers-color-scheme: dark) { .home-board { box-shadow: none; } }"))
                    .isEmpty();
        }
    }
}
