package com.gitjoop.web.rules;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.UnaryOperator;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/**
 * 렌더링 결과의 CSS (06-code-rules.md §6-2): 페이지를 그린 HTML이 {@code <link rel="stylesheet">}로 부르는 CSS를 그 순서대로
 * 받아 이은 것. {@code var()}는 그 CSS와 페이지 {@code <style>}의 {@code :root}로 푼다. 소스 파일의 위치·나누기를 직접 읽지 않으므로
 * 파일을 나누거나 옮겨도 화면이 받는 CSS가 같으면 같은 결과다.
 */
public final class RenderedCss {

    static final Pattern COMMENT = Pattern.compile("(?s)/\\*.*?\\*/");
    static final Pattern VAR = Pattern.compile("var\\(\\s*(--[a-zA-Z0-9-]+)\\s*\\)");
    static final Pattern DECLARATION = Pattern.compile("(--[a-zA-Z0-9-]+)\\s*:\\s*([^;}]+)");

    private RenderedCss() {}

    /** 공개 페이지(공통 head를 쓰는 개인정보 처리방침)가 부르는 CSS 전부(주석 포함). */
    public static String publicPage(MockMvc mvc) throws Exception {
        String html = body(mvc, get("/privacy"));
        return linked(mvc, html, UnaryOperator.identity());
    }

    /** {@code html}이 부르는 스타일시트를 순서대로 받아 이은 CSS. {@code asset}으로 요청을 고친다(관리 포트 등). */
    public static String linked(MockMvc mvc, String html, UnaryOperator<MockHttpServletRequestBuilder> asset)
            throws Exception {
        Document page = Jsoup.parse(html);
        StringBuilder css = new StringBuilder();
        for (Element link : page.select("link[rel=stylesheet]")) {
            css.append(body(mvc, asset.apply(get(link.attr("href"))))).append('\n');
        }
        assertThat(css).as("페이지가 부르는 스타일시트").isNotEmpty();
        return css.toString();
    }

    public static String withoutComments(String css) {
        return COMMENT.matcher(css).replaceAll("");
    }

    /** 미디어 쿼리 블록을 뺀 CSS. */
    public static String withoutMedia(String css) {
        StringBuilder out = new StringBuilder();
        int i = 0;
        while (i < css.length()) {
            int media = css.indexOf("@media", i);
            if (media < 0) {
                out.append(css, i, css.length());
                break;
            }
            out.append(css, i, media);
            int depth = 0;
            int j = css.indexOf('{', media);
            for (; j < css.length(); j++) {
                if (css.charAt(j) == '{') {
                    depth++;
                }
                if (css.charAt(j) == '}' && --depth == 0) {
                    break;
                }
            }
            i = j + 1;
        }
        return out.toString();
    }

    /** {@code @media (min-width: …)} 블록들의 안쪽을 이은 것. 한 단계 내어 써서 {@link #rule}로 찾을 수 있다. */
    public static String minWidth(String css, String width) {
        Matcher m = Pattern.compile("(?ms)^@media \\(min-width: " + Pattern.quote(width) + "\\) \\{\\n(.*?)^}")
                .matcher(withoutComments(css));
        StringBuilder out = new StringBuilder();
        while (m.find()) {
            out.append(m.group(1).replaceAll("(?m)^ {4}", ""));
        }
        assertThat(out).as("@media (min-width: %s) 블록", width).isNotEmpty();
        return out.toString();
    }

    /** 줄 맨 앞에서 시작하는(미디어 쿼리 밖) {@code selector { … }} 규칙 중 첫 규칙의 선언 블록. */
    public static String rule(String css, String selector) {
        Matcher m = Pattern.compile("(?m)^" + Pattern.quote(selector) + "\\s*\\{([^}]*)}")
                .matcher(withoutComments(css));
        assertThat(m.find()).as("페이지가 부르는 CSS에 '%s' 규칙이 있다", selector).isTrue();
        return m.group(1);
    }

    /** {@link #rule} 규칙의 {@code property} 값. */
    public static String declaration(String css, String selector, String property) {
        Matcher decl = Pattern.compile("(?:^|[;\\s])" + Pattern.quote(property) + "\\s*:\\s*([^;]+)")
                .matcher(rule(css, selector));
        assertThat(decl.find()).as(selector + " " + property).isTrue();
        return decl.group(1).trim();
    }

    /** 미디어 쿼리 밖 {@code :root} 블록들의 변수 선언(뒤에 나온 값이 이김). */
    public static Map<String, String> rootVariables(String css) {
        Map<String, String> vars = new LinkedHashMap<>();
        Matcher root = Pattern.compile("(?s):root\\s*\\{([^}]*)}").matcher(withoutMedia(withoutComments(css)));
        while (root.find()) {
            Matcher d = DECLARATION.matcher(root.group(1));
            while (d.find()) {
                vars.put(d.group(1), d.group(2).trim());
            }
        }
        return vars;
    }

    /** {@code value} 안의 {@code var(--이름)}을 {@code vars}의 값으로 푼다(값 안의 var()도). 없는 변수면 실패. */
    public static String resolve(String value, Map<String, String> vars) {
        String current = value;
        for (int depth = 0; depth < 10; depth++) {
            Matcher m = VAR.matcher(current);
            if (!m.find()) {
                return current;
            }
            StringBuilder out = new StringBuilder();
            do {
                String name = m.group(1);
                assertThat(vars).as("CSS 변수 %s", name).containsKey(name);
                m.appendReplacement(out, Matcher.quoteReplacement(vars.get(name)));
            } while (m.find());
            m.appendTail(out);
            current = out.toString();
        }
        throw new AssertionError("var()가 너무 깊게 겹쳤습니다: " + value);
    }

    private static String body(MockMvc mvc, MockHttpServletRequestBuilder request) throws Exception {
        return mvc.perform(request)
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString(StandardCharsets.UTF_8);
    }
}
