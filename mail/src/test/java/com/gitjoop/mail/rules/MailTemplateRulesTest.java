package com.gitjoop.mail.rules;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BiFunction;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * 메일 템플릿 검사 (06-code-rules.md §2.1, §4: FS-1, FS-3, FS-4, FS-6, FS-7, W-1, W-2, W-3, W-5, M-1). 실제 파일은 위반이 0이고,
 * 규칙마다 일부러 어긴 예시가 그 규칙의 메시지로 실패한다(06 §6-3).
 */
class MailTemplateRulesTest {

    static List<String> overTemplates(BiFunction<String, String, List<String>> rule) {
        List<String> out = new ArrayList<>();
        for (String path : MailTemplateRules.templates()) {
            out.addAll(rule.apply(path, MailTemplateRules.template(path)));
        }
        return out;
    }

    @Test
    void 검사_대상_파일이_있다() {
        assertThat(MailTemplateRules.templates())
                .contains(
                        "mail/daily.html",
                        "mail/daily.txt",
                        "mail/verify.html",
                        "mail/verify.txt",
                        "mail/operator-alert.txt",
                        "mail/fragments/cards.html",
                        "mail/fragments/card.txt");
    }

    @Test
    void FS_1_템플릿_식에_판정_계산이_없고_th_with가_없다() {
        assertThat(overTemplates(MailTemplateRules::fs1)).isEmpty();
        assertThat(overTemplates((p, c) -> c.contains("th:with") ? List.of(p) : List.of()))
                .isEmpty();
    }

    @Test
    void FS_3_메일_템플릿은_mail과_mail_fragments에만_있다() {
        assertThat(overTemplates(MailTemplateRules::fs3)).isEmpty();
    }

    @Test
    void FS_4_조각은_mail_fragments에만_있다() {
        assertThat(overTemplates(MailTemplateRules::fs4)).isEmpty();
    }

    @Test
    void FS_6_메일_style의_색은_theme_light_토큰만_쓴다() {
        assertThat(overTemplates(MailTemplateRules::fs6)).isEmpty();
    }

    @Test
    void FS_7_인라인_스크립트와_on_속성이_없다() {
        assertThat(overTemplates(MailTemplateRules::fs7)).isEmpty();
    }

    @Test
    void W_1_바깥_주소에서_불러오지_않는다() {
        assertThat(overTemplates(MailTemplateRules::w1)).isEmpty();
    }

    @Test
    void W_2_th_utext가_없다() {
        assertThat(overTemplates(MailTemplateRules::w2)).isEmpty();
    }

    @Test
    void W_3_색_코드와_색_함수가_없다() {
        assertThat(overTemplates(MailTemplateRules::w3)).isEmpty();
    }

    @Test
    void W_5_브랜드_그림_주소는_메일_그림_조각에만_있다() {
        assertThat(overTemplates(MailTemplateRules::w5)).isEmpty();
        assertThat(MailTemplateRules.templates()).containsAll(MailTemplateRules.BRAND_FRAGMENTS);
    }

    @Test
    void M_1_SVG_웹_글꼴_style_link_script가_없다() {
        assertThat(overTemplates(MailTemplateRules::m1)).isEmpty();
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
                    "<body th:with=\"c=${theme.light}, font=${theme.fontMail}\">",
                    "<td th:with=\"kind=${card.kind.name()}\">",
                    "<table th:if=\"${kind == 'FULL'}\">",
                    "<tr th:if=\"${digest.totalCount == 0}\">",
                    "<span th:style=\"|color:${trendName == 'UP' ? c['up'] : (trendName == 'DOWN' ? c['down'] : c['x'])};|\">",
                    "[# th:if=\"${card.kind.name() == 'FULL'}\"]x[/]",
                    "<td th:if='${a and b}'>",
                    "<td th:if=${a.b.isEmpty()}>",
                    "<td th:replace=\"~{fragments/card :: full-card(${a} == 'b')}\"></td>",
                    "<td th:replace=\"~{fragments/card :: full-card(${a} and ${b})}\"></td>",
                    "<a th:href=\"@{/archive(page=${a.page} - 1)}\">",
                    "<td th:if=\"${a instanceof b}\">",
                    "<td th:if=\"${a.name matches 'x'}\">",
                    "<td th:text=\"${a.count + 1}\">",
                    "<td th:text=\"${a['x' + b]}\">",
                    "<td th:switch=\"${span.kind + ''}\"><strong th:case=\"BOLD\">x</strong></td>",
                    "<strong th:case=\"BOLD\">x</strong>",
                    "<td th:text=\"${span.kind + ''}\">",
                    "<td th:text=\"${'' + span.kind}\">",
                    "<td th:text=\"|${span.kind}|\">",
                    "<td th:if=\"${card.detailView != null ? true : card.detail != null}\">",
                    "<td th:if=\"${a ? b : false}\">",
                    "<td th:if=\"${a ? false : true}\">",
                    "<td th:text=\"${a} + ''\">",
                    "<td th:if=\"${a} ? true : ${b}\">",
                    "<td th:if=\"${a} ? ${true} : ${b}\">",
                    "<td th:if=\"${a} ? ${b} : *{(false)}\">",
                    "<td th:text=\"${S + 1}\">",
                    "<td th:if=\"${a ? 'false' : b}\">",
                    "<td th:unless=\"${a ? 'true' : b}\">",
                    "<td th:unless=\"${a ? b : 'true'}\">",
                    "<td th:if=\"${a} ? 'false' : ${b}\">",
                    "<td data-th-unless=\"${a ? 'false' : b}\">",
                    "<td th:if=\"${a ? 'False' : b}\">",
                    "<td th:if=\"${a ? b : 'FALSE'}\">",
                    "<td th:unless=\"${a ? b : ' true '}\">",
                    "<td th:if=\"${a} ? |false| : ${b}\">",
                    "<td th:unless=\"${a} ? ${b} : |True|\">",
                    "<td th:if=\"${a} ? |${false}| : ${b}\">",
                    "<td th:unless=\"${a} ? ${b} : | ${true} |\">",
                    "<td th:if=\"${a ? 'off' : b}\">",
                    "<td th:if=\"${a ? 'x' : b}\">",
                    "<td th:if=\"${a ? 0 : b}\">",
                    "<td th:unless=\"${a ? b : c}\">",
                    "<td th:if=\"${a != null ? a.ok : b}\">",
                    "<td th:if=\"${a ?: b}\">",
                    "<td th:unless=\"${a ?: false}\">",
                    "<td th:if=\"${a != null ? b : c}\">",
                    "<td th:if=\"${a} ? ${b} : ${c}\">",
                    "<td th:if=\"${a} ?: ${b}\">",
                    "<td th:if=\"|x${a ? b : c}|\">",
                    "<td th:unless=\"${a ? ' True ' : b}\">",
                    "<td th:if=\"${a ? |false| : b}\">",
                    "<td th:unless=\"${a ? 'a?b' : 'c:d'}\">",
                    "<td th:if=\"*{a ?: b}\">",
                    "[# th:if=\"${a ? b : c}\"]x[/]",
                    "<td data-th-unless=\"${a ?: b}\">",
                    "[[${#strings.toUpperCase(site.name)}]]"
                })
        void FS_1(String template) {
            failsWith(MailTemplateRules.fs1("mail/example.html", template), "[FS-1] ");
        }

        @Test
        void FS_1_메시지에_발견한_식과_이유가_나온다() {
            assertThat(MailTemplateRules.fs1(
                            "mail/example.html",
                            "<td th:switch=\"${span.kind + ''}\"><strong th:case=\"BOLD\">x</strong></td>"))
                    .containsExactly(
                            ExpressionRule.message("mail/example.html: th:switch=\"${span.kind + ''}\"", "th:switch"),
                            ExpressionRule.message("mail/example.html: th:case=\"BOLD\"", "th:case"));
            assertThat(MailTemplateRules.fs1("mail/example.html", "<td th:text=\"${span.kind + ''}\">"))
                    .singleElement()
                    .asString()
                    .contains("${span.kind + ''}", "빈 글자 잇기");
            assertThat(MailTemplateRules.fs1("mail/example.html", "<td th:text=\"|${span.kind}|\">"))
                    .singleElement()
                    .asString()
                    .contains("|${span.kind}|", "빈 글자 치환");
            assertThat(MailTemplateRules.fs1("mail/example.html", "<td th:if=\"${a ? b : false}\">"))
                    .singleElement()
                    .asString()
                    .contains("${a ? b : false}", "true·false가 있는 3항");
            assertThat(MailTemplateRules.fs1("mail/example.html", "<td th:if=\"${a ? 'off' : b}\">"))
                    .containsExactly(ExpressionRule.message(
                            "mail/example.html: th:if=\"${a ? 'off' : b}\"", "th:if·th:unless 안의 3항·?:"));
            assertThat(MailTemplateRules.fs1("mail/example.html", "<td th:unless=\"${a ?: false}\">"))
                    .singleElement()
                    .asString()
                    .contains("${a ?: false}", "th:if·th:unless 안의 3항·?:");
        }

        @Test
        void FS_1_허용하는_식은_통과한다() {
            String ok = "<td th:style=\"|color:${theme.light['preview-text'] ?: theme.light['text']};|\""
                    + " th:attr=\"bgcolor=${theme.light['bg']}\">"
                    + "<p th:style=\"|margin:${card.hook != null ? '0' : '10px'} 0;|\" th:if=\"${card.full}\">"
                    + "[# th:if=\"${digest.empty}\"]x[/][# th:each=\"card : ${digest.top10}\"][[${card.rankLabel}]][/]"
                    + "<td th:if='${card.full}'></td><a th:href=\"@{${card.url}(utm=${site.name})}\"></a>"
                    + "<td th:text=\"${' · ' + s.title}\"><a th:href=\"|#${s.anchorId}|\"></a>"
                    + "<td th:text=\"|${s.number}.|\"></td><td th:text=\"${x != null ? '보기' : '없음'}\">"
                    + "<td th:text=\"|${x} ${y}|\"></td><td th:text=\"${E + 'x'}\"></td>"
                    + "<td th:attr=\"aria-invalid=${e} ? 'true' : null\"></td>"
                    + "<td th:text=\"${a ? 'true' : 'false'}\"></td><td th:if=\"${label == null}\"></td>"
                    + "<td th:if=\"${card.hasDetail}\"></td><td th:unless=\"${!x}\"></td>"
                    + "<td th:if=\"${x != null}\"></td><td th:if=\"${!#lists.isEmpty(rows)}\"></td>"
                    + "<td th:text=\"${x ?: '없음'}\"></td><td th:if=\"${'a?b' + x}\"></td>"
                    + "<td th:value=\"${a ? 'False' : b}\"></td><td th:text=\"${a} ? |false| : ${b}\"></td>";
            assertThat(MailTemplateRules.fs1("mail/example.html", ok)).isEmpty();
        }

        @Test
        void FS_3() {
            failsWith(MailTemplateRules.fs3("mail/parts/card.html", ""), MailTemplateRules.FS3);
            failsWith(MailTemplateRules.fs3("other/card.html", ""), MailTemplateRules.FS3);
        }

        @Test
        void FS_4() {
            failsWith(
                    MailTemplateRules.fs4("mail/daily.html", "<td th:fragment=\"card(card)\"></td>"),
                    MailTemplateRules.FS4);
        }

        @Test
        void FS_6() {
            failsWith(MailTemplateRules.fs6("mail/x.html", "<td style=\"color:white;\">"), MailTemplateRules.FS6);
            failsWith(
                    MailTemplateRules.fs6("mail/x.html", "<td th:style=\"|color:${card.color};|\">"),
                    MailTemplateRules.FS6);
            failsWith(
                    MailTemplateRules.fs6("mail/x.html", "<td th:style=\"|border:1px solid #e5e7eb;|\">"),
                    MailTemplateRules.FS6);
            assertThat(MailTemplateRules.fs6(
                            "mail/x.html",
                            "<td th:style=\"|border-left:3px solid ${theme.light['accent']};text-decoration:none;|\">"))
                    .isEmpty();
        }

        @Test
        void FS_7() {
            failsWith(MailTemplateRules.fs7("mail/x.html", "<script>go()</script>"), MailTemplateRules.FS7);
            failsWith(MailTemplateRules.fs7("mail/x.html", "<a onclick=\"go()\">x</a>"), MailTemplateRules.FS7);
        }

        @Test
        void W_1() {
            failsWith(
                    MailTemplateRules.w1("mail/x.html", "<img src=\"https://cdn.example.com/a.png\" alt=\"\">"),
                    MailTemplateRules.W1);
            failsWith(
                    MailTemplateRules.w1("mail/x.html", "<td style=\"background:url(//x/a.png)\">"),
                    MailTemplateRules.W1);
        }

        @Test
        void W_2() {
            failsWith(MailTemplateRules.w2("mail/x.html", "<p th:utext=\"${card.reason}\"></p>"), MailTemplateRules.W2);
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
            assertThat(MailTemplateRules.w2("mail/x.html", template))
                    .isNotEmpty()
                    .allSatisfy(
                            v -> assertThat(v).startsWith(MailTemplateRules.W2).contains("mail/x.html"));
        }

        @Test
        void W_2_style_th_inline_css_안의_식과_이스케이프하는_식은_통과한다() {
            assertThat(MailTemplateRules.w2(
                            "mail/x.html",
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
            failsWith(MailTemplateRules.w2("mail/x.html", template), MailTemplateRules.W2);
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
            assertThat(MailTemplateRules.w2("mail/x.html", template))
                    .contains(MailTemplateRules.W2
                            + " 위치: mail/x.html (<style>·<script>·<textarea>·<title>은 />로 닫지 않습니다)")
                    .allSatisfy(v -> assertThat(v).startsWith(MailTemplateRules.W2));
        }

        @Test
        void W_2_th_block_자기_닫기와_여닫는_내용_요소는_통과한다() {
            assertThat(MailTemplateRules.w2(
                            "mail/x.html",
                            "<th:block th:replace=\"~{x}\"/><img src=\"/a.png\" alt=\"\"/>"
                                    + "<style th:inline=\"css\">a {}</style><title th:text=\"${t}\">t</title>"))
                    .isEmpty();
        }

        @Test
        void W_2_data_th_inline_css_안의_식과_파서_주석_안의_식은_통과한다() {
            assertThat(MailTemplateRules.w2(
                            "mail/x.html", "<style data-th-inline=\"css\">a { b: [(${theme.webFace})]; }</style>"))
                    .isEmpty();
            assertThat(MailTemplateRules.w2(
                            "mail/x.html", "<!--/* [(${x})] */--><p>a</p><!--/* <p th:utext=\"${x}\"></p> */-->"))
                    .isEmpty();
        }

        @Test
        void FS_1_프로토타입_전용_주석_안의_식도_보고_파서_주석_안의_식은_보지_않는다() {
            failsWith(MailTemplateRules.fs1("mail/x.html", "<!--/*/ <p th:if=\"${a == b}\"></p> /*/-->"), "[FS-1] ");
            assertThat(MailTemplateRules.fs1("mail/x.html", "<!--/* <p th:if=\"${a == b}\"></p> */-->"))
                    .isEmpty();
        }

        /** FE-029: 메일 템플릿이 그림 주소를 직접 쓰면 실패하고, 그림 조각에 자리 이름만 넘기면 통과한다(06 W-5 ①). */
        @Test
        void W_5() {
            failsWith(
                    MailTemplateRules.w5(
                            "mail/daily.html",
                            "<img th:src=\"${site.baseUrl + '/brand/png/mole-04-sleepy-160.png'}\" alt=\"x\">"),
                    MailTemplateRules.W5);
            failsWith(
                    MailTemplateRules.w5(
                            "mail/fragments/cards.html",
                            "<img th:src=\"${site.baseUrl + '/brand/png/' + card.face.file + '-80.png'}\" alt=\"x\">"),
                    MailTemplateRules.W5);
            assertThat(MailTemplateRules.w5(
                            "mail/daily.html",
                            "<img th:replace=\"~{mail/fragments/images.html :: head-face('mole-04-sleepy', 'x')}\">"))
                    .isEmpty();
            assertThat(MailTemplateRules.w5(
                            "mail/fragments/images.html",
                            "<img th:src=\"${site.baseUrl + '/brand/png/' + file + '-80.png'}\" alt=\"x\">"))
                    .isEmpty();
        }

        @Test
        void W_3() {
            failsWith(MailTemplateRules.w3("mail/x.html", "<td style=\"color:#111827\">"), MailTemplateRules.W3);
            failsWith(MailTemplateRules.w3("mail/x.html", "<td style=\"color:rgb(0,0,0)\">"), MailTemplateRules.W3);
        }

        @ParameterizedTest
        @ValueSource(
                strings = {
                    "<svg></svg>",
                    "<img src=\"/brand/logo.svg\">",
                    "<style>a{}</style>",
                    "<link rel=\"stylesheet\" href=\"/site.css\">",
                    "<script src=\"/a.js\"></script>",
                    "<td style=\"font-family:x\">@font-face</td>"
                })
        void M_1(String template) {
            failsWith(MailTemplateRules.m1("mail/x.html", template), MailTemplateRules.M1);
        }
    }
}
