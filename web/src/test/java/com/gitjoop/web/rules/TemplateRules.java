package com.gitjoop.web.rules;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Attribute;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.jsoup.nodes.Range;
import org.jsoup.parser.Parser;

/**
 * 웹 템플릿·CSS 검사 (06-code-rules.md §4: FS-1, FS-3, FS-4, FS-5, FS-7, W-1, W-2, W-3, W-5). 검사마다 파일 하나(웹 템플릿은
 * {@code templates/} 아래 경로, CSS는 {@code static/} 아래 경로)와 그 내용을 받아 위반 메시지 목록을 돌려준다.
 */
final class TemplateRules {

    static final Path RESOURCES = Path.of("src/main/resources");
    static final Path TEMPLATES = RESOURCES.resolve("templates");
    static final Path STATIC = RESOURCES.resolve("static");

    static final String FS3 = "[FS-3] 페이지는 공통 head·header·footer 조각을 쓰고 pages/·fragments/·error/·admin/에만 둡니다."
            + " (design/06-code-rules.md FS-3)";
    static final String FS4 = "[FS-4] 부품은 fragments/의 조각 하나로 만들고 페이지는 th:replace로 부릅니다. (design/06-code-rules.md FS-4)";
    static final String FS5 =
            "[FS-5] 웹에서는 style 속성·id 선택자·!important를 쓰지 않습니다. site.css의 클래스로 옮기세요." + " (design/06-code-rules.md FS-5)";
    static final String FS5_SPLIT =
            "[FS-5] 요소 선택자만 쓰는 규칙과 :root는 base.css, 클래스가 든 규칙은 site.css에 둡니다." + " (design/06-code-rules.md FS-5)";
    static final String FS7 = "[FS-7] 스크립트는 static/js/의 .js 파일로 두고 th:src=\"@{/js/…}\"와 defer로 부르세요."
            + " 인라인 script·on… 속성은 쓰지 않습니다. (design/06-code-rules.md FS-7)";
    static final String W1 = "[W-1] 바깥 주소에서 script·CSS·글꼴·그림을 불러오지 않습니다. 파일을 web의 static/에 두고 @{/…}로 부르세요."
            + " (design/06-code-rules.md W-1)";
    static final String W2 =
            "[W-2] th:utext 대신 th:text를 쓰세요. 꾸밈은 서버가 조각(InlineSpan)으로 나눠 줍니다." + " (design/06-code-rules.md W-2)";
    static final String SELF_CLOSED = " (<style>·<script>·<textarea>·<title>은 />로 닫지 않습니다)";
    static final Pattern UNESCAPED_INLINE = Pattern.compile("\\[\\(");
    static final String W3 = "[W-3] 색 값은 theme.yml(관리 화면은 admin/admin-tokens.css)에만 둡니다. CSS는 var(--토큰),"
            + " 메일은 theme.light['토큰']을 쓰세요. (design/06-code-rules.md W-3)";

    static final String W5 = "[W-5] 브랜드 그림 주소는 fragments/mascot.html·scene.html·로고 조각·head 조각(메일은 메일 그림 조각)에서만 만들고,"
            + " 페이지는 자리 이름만 넘깁니다. 파일은 static/brand/에 있어야 하고, 웹 그림은 /brand/svg/의 SVG입니다."
            + " (design/06-code-rules.md W-5)";
    /** W-5: {@code brand/} 주소를 만들어도 되는 조각(두더지·장면·로고·파비콘). FE-029가 로고 조각으로 {@code fragments/logo.html}을 골랐다. */
    static final Set<String> BRAND_FRAGMENTS =
            Set.of("fragments/mascot.html", "fragments/scene.html", "fragments/logo.html", "fragments/head.html");

    static final Set<String> FOLDERS = Set.of("pages", "fragments", "error", "admin");
    static final String ADMIN_FRAGMENTS = "admin/fragments.html";
    static final String HEAD = "fragments/head.html";
    /** 화면 템플릿이 머리를 부르는 여섯 글자(04 §7.0, 06 FS-3, gitjoop-docs#202, FE-038의 burrow). 인자는 글자 true만. */
    static final List<String> HEADER_CALLS = List.of(
            "~{fragments/header :: header}",
            "~{fragments/header :: header(reposCurrent=true)}",
            "~{fragments/header :: header(datesCurrent=true)}",
            "~{fragments/header :: header(burrow=true)}",
            "~{fragments/header :: header(reposCurrent=true, burrow=true)}",
            "~{fragments/header :: header(datesCurrent=true, burrow=true)}");

    static final Pattern HEADER_CALL = Pattern.compile("~\\{\\s*fragments/header\\s*::[^}]*}");
    static final String TOKEN_FILE = "admin/admin-tokens.css";
    static final Map<String, String> PART_FILES = Map.of(
            "card", "fragments/card.html",
            "rank-chip", "fragments/rank.html",
            "mascot", "fragments/mascot.html",
            "logo-plate", "fragments/logo.html",
            "subscribe-form", "fragments/subscribe-form.html");

    static final Pattern CLASS_ATTRIBUTE = Pattern.compile("(?:data-)?th[:-]class(?:append)?");
    static final Pattern CLASS_LITERAL = Pattern.compile("'([^']*)'");
    static final Pattern VARIABLE_EXPRESSION = Pattern.compile("[$*#@~]\\{[^}]*}");
    static final Pattern CLASS_WORD = Pattern.compile("(?<![\\w.-])[A-Za-z_][\\w-]*(?![\\w.(-])");
    static final Pattern DECLARATION_AT_RULE =
            Pattern.compile("@(?:-[a-z]+-)?(?:font-face|keyframes|page|property|counter-style|font-feature-values)\\b");
    static final Pattern PARSER_COMMENT = Pattern.compile("(?s)<!--.*?-->");
    static final Pattern CSS_COMMENT = Pattern.compile("(?s)/\\*.*?\\*/");
    static final Pattern HEX_COLOR = Pattern.compile("#[0-9a-fA-F]{3,8}(?![0-9a-zA-Z_-])");
    static final Pattern COLOR_FUNCTION =
            Pattern.compile("\\b(rgba?|hsla?|hwb|lab|lch|oklab|oklch|color|color-mix)\\(", Pattern.CASE_INSENSITIVE);
    static final Pattern DECLARATION = Pattern.compile("([a-zA-Z-]+)\\s*:\\s*([^;{}]+)");
    static final Pattern COLOR_PROPERTY = Pattern.compile(
            "color|background(-color|-image)?|border(-(top|right|bottom|left))?(-color)?|outline(-color)?"
                    + "|text-decoration(-color)?|fill|stroke|caret-color|accent-color|box-shadow|text-shadow");
    static final Set<String> NOT_COLOR_WORDS = Set.of(
            "var",
            "transparent",
            "currentcolor",
            "inherit",
            "initial",
            "unset",
            "none",
            "solid",
            "dashed",
            "dotted",
            "double",
            "px",
            "rem",
            "em",
            "underline",
            "auto",
            "circle",
            "at");
    static final Pattern EXTERNAL = Pattern.compile("^\\s*(@\\{\\s*)?'?(https?:)?//", Pattern.CASE_INSENSITIVE);
    static final Pattern CSS_EXTERNAL =
            Pattern.compile("url\\(\\s*['\"]?(https?:)?//|@import", Pattern.CASE_INSENSITIVE);
    static final Pattern STYLE_ATTRIBUTE = Pattern.compile("(?<![\\w-])(?:(?:data-)?th[:-])?style\\s*=");

    private TemplateRules() {}

    // ── 파일 목록 ─────────────────────────────────────────────

    /** {@code templates/} 아래 모든 웹 템플릿의 상대 경로. */
    static List<String> templates() {
        return list(TEMPLATES, "");
    }

    /** {@code static/} 아래 모든 CSS의 상대 경로. */
    static List<String> stylesheets() {
        return list(STATIC, ".css");
    }

    static String template(String path) {
        return read(TEMPLATES.resolve(path));
    }

    static String stylesheet(String path) {
        return read(STATIC.resolve(path));
    }

    private static List<String> list(Path root, String suffix) {
        try (Stream<Path> files = Files.walk(root)) {
            return files.filter(Files::isRegularFile)
                    .filter(p -> p.toString().endsWith(suffix))
                    .map(p -> root.relativize(p).toString().replace('\\', '/'))
                    .sorted()
                    .toList();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static String read(Path path) {
        try {
            return Files.readString(path);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    static String withoutComments(String template) {
        return PARSER_COMMENT.matcher(template).replaceAll("");
    }

    static String at(String message, String where) {
        return message + " 위치: " + where;
    }

    // ── 템플릿 검사 ───────────────────────────────────────────

    static List<String> fs1(String path, String content) {
        return ExpressionRule.violations(path, content);
    }

    static List<String> fs3(String path, String content) {
        List<String> out = new ArrayList<>();
        String folder = path.contains("/") ? path.substring(0, path.indexOf('/')) : "";
        String html = withoutComments(content);
        if (!FOLDERS.contains(folder) || path.indexOf('/') != path.lastIndexOf('/')) {
            out.add(at(FS3, path + " (폴더)"));
        }
        if (folder.equals("pages") || folder.equals("error")) {
            for (String call : List.of("~{fragments/head :: head}", "~{fragments/footer :: footer}")) {
                if (!html.contains(call)) {
                    out.add(at(FS3, path + " (" + call + " 없음)"));
                }
            }
            Matcher header = HEADER_CALL.matcher(html);
            boolean hasHeader = false;
            boolean burrowBody = Jsoup.parse(html).body().hasClass("burrow");
            while (header.find()) {
                hasHeader = true;
                if (!HEADER_CALLS.contains(header.group())) {
                    out.add(at(FS3, path + " (" + header.group() + "는 머리 호출 여섯 가지가 아님: " + HEADER_CALLS + ")"));
                }
                if (header.group().contains("burrow=true") != burrowBody) {
                    out.add(at(FS3, path + " (머리 인자 burrow=true와 body의 burrow 클래스는 함께만)"));
                }
            }
            if (!hasHeader) {
                out.add(at(FS3, path + " (~{fragments/header :: header} 없음)"));
            }
        }
        if (folder.equals("admin") && !path.equals(ADMIN_FRAGMENTS)) {
            for (String call : List.of("~{admin/fragments :: head(", "~{admin/fragments :: top}")) {
                if (!html.contains(call)) {
                    out.add(at(FS3, path + " (" + call + " 없음)"));
                }
            }
        }
        if (!path.equals(HEAD) && Pattern.compile("<style[\\s>]").matcher(html).find()) {
            out.add(at(FS3, path + " (<style>은 " + HEAD + "에만)"));
        }
        return out;
    }

    static List<String> fs4(String path, String content) {
        List<String> out = new ArrayList<>();
        String html = withoutComments(content);
        boolean fragmentFile = path.startsWith("fragments/") || path.equals(ADMIN_FRAGMENTS);
        if (!fragmentFile && html.contains("th:fragment=")) {
            out.add(at(FS4, path + " (th:fragment)"));
        }
        for (Element e : Jsoup.parse(html).getAllElements()) {
            for (Attribute attribute : e.attributes()) {
                String name = attribute.getKey();
                Set<String> classes = name.equals("class")
                        ? e.classNames()
                        : CLASS_ATTRIBUTE.matcher(name).matches() ? literalClasses(attribute.getValue()) : Set.of();
                for (String cls : classes) {
                    String home = PART_FILES.get(cls);
                    if (home != null && !home.equals(path)) {
                        out.add(at(FS4, path + " (" + name + "=\"" + cls + "\"는 " + home + "에만)"));
                    }
                }
            }
        }
        return out;
    }

    /** {@code th:class}·{@code th:classappend} 식에 글자로 적힌 클래스: {@code '…'} 안의 낱말과 {@code ${…}} 밖에 따옴표 없이 쓴 낱말. */
    static Set<String> literalClasses(String expression) {
        Set<String> out = new LinkedHashSet<>();
        Matcher literal = CLASS_LITERAL.matcher(expression);
        while (literal.find()) {
            out.addAll(List.of(literal.group(1).trim().split("\\s+")));
        }
        String bare = VARIABLE_EXPRESSION
                .matcher(CLASS_LITERAL.matcher(expression).replaceAll(" "))
                .replaceAll(" ");
        Matcher word = CLASS_WORD.matcher(bare);
        while (word.find()) {
            out.add(word.group());
        }
        out.remove("");
        return out;
    }

    static List<String> fs5Template(String path, String content) {
        List<String> out = new ArrayList<>();
        Matcher m = STYLE_ATTRIBUTE.matcher(withoutComments(content));
        while (m.find()) {
            out.add(at(FS5, path + " (" + m.group().trim() + ")"));
        }
        return out;
    }

    static List<String> fs7(String path, String content) {
        List<String> out = new ArrayList<>();
        String html = withoutComments(content);
        Document doc = Jsoup.parse(html);
        for (Element script : doc.select("script")) {
            if (!script.data().isBlank()) {
                out.add(at(FS7, path + " (인라인 <script>)"));
            }
            String src = scriptSource(script);
            if (!src.startsWith("/js/")) {
                out.add(at(FS7, path + " (<script> src=\"" + src + "\"는 /js/ 아래가 아님)"));
            }
            if (!script.hasAttr("defer") && !script.attr("type").equalsIgnoreCase("module")) {
                out.add(at(FS7, path + " (<script>에 defer·type=\"module\" 없음)"));
            }
        }
        for (Element e : doc.getAllElements()) {
            for (Attribute a : e.attributes()) {
                String key = a.getKey().toLowerCase(Locale.ROOT).replaceFirst("^(data-)?th[:-]", "");
                if (key.matches("on[a-z]+")) {
                    out.add(at(FS7, path + " (" + a.getKey() + ")"));
                }
            }
        }
        if (html.toLowerCase(Locale.ROOT).contains("javascript:")) {
            out.add(at(FS7, path + " (javascript:)"));
        }
        return out;
    }

    /** {@code src}·{@code th:src}의 값에서 {@code @{…}}를 벗긴 주소, 없으면 빈 글자. */
    static String scriptSource(Element script) {
        for (Attribute a : script.attributes()) {
            if (a.getKey().replaceFirst("^(data-)?th[:-]", "").equals("src")) {
                return a.getValue().trim().replaceFirst("^@\\{\\s*(.*?)\\s*}$", "$1");
            }
        }
        return "";
    }

    static List<String> w1Template(String path, String content) {
        List<String> out = new ArrayList<>();
        String html = withoutComments(content);
        for (Element e : Jsoup.parse(html).select("link, script, img, iframe, source, video, audio, embed, object")) {
            for (Attribute a : e.attributes()) {
                String key = a.getKey().replaceFirst("^(data-)?th[:-]", "");
                if (Set.of("src", "href", "srcset", "data", "poster").contains(key)
                        && EXTERNAL.matcher(a.getValue()).find()) {
                    out.add(at(W1, path + " (<" + e.tagName() + " " + a.getKey() + "=\"" + a.getValue() + "\">)"));
                }
            }
        }
        if (CSS_EXTERNAL.matcher(html).find()) {
            out.add(at(W1, path + " (url()·@import)"));
        }
        return out;
    }

    /** W-2: {@code th:utext}와, {@code <style th:inline="css">} 요소 밖의 이스케이프하지 않는 인라인 식 {@code [(…)]}. */
    static List<String> w2(String path, String content) {
        List<String> out = new ArrayList<>();
        String html = ExpressionRule.PARSER_COMMENT.matcher(content).replaceAll("");
        if (Pattern.compile("(?:data-)?th[:-]utext\\s*=").matcher(html).find()) {
            out.add(at(W2, path));
        }
        if (UNESCAPED_INLINE.matcher(withoutCssInlineStyles(html)).find()) {
            out.add(at(W2, path + " ([(…)]는 <style th:inline=\"css\"> 안에서만)"));
        }
        if (selfClosedContentElement(html)) {
            out.add(at(W2, path + SELF_CLOSED));
        }
        return out;
    }

    /** W-2: {@code <style>}·{@code <script>}·{@code <textarea>}·{@code <title>}의 여는 태그 원문이 {@code />}로 끝나는지. */
    static boolean selfClosedContentElement(String html) {
        Document doc = Jsoup.parse(html, "", Parser.htmlParser().setTrackPosition(true));
        for (Element e : doc.select("style, script, textarea, title")) {
            Range start = e.sourceRange();
            if (start.isTracked()
                    && html.substring(start.startPos(), start.endPos()).endsWith("/>")) {
                return true;
            }
        }
        return false;
    }

    /** W-2 예외 요소: {@code th:inline}·{@code data-th-inline} 속성 값이 {@code css}인 {@code <style>}을 여는 태그부터 닫는 태그까지 뺀 글자. */
    static String withoutCssInlineStyles(String html) {
        Document doc = Jsoup.parse(html, "", Parser.htmlParser().setTrackPosition(true));
        StringBuilder out = new StringBuilder();
        int from = 0;
        for (Element style : doc.select("style")) {
            String inline = style.hasAttr("th:inline") ? style.attr("th:inline") : style.attr("data-th-inline");
            if (!inline.equalsIgnoreCase("css")) {
                continue;
            }
            Range end = style.endSourceRange();
            out.append(html, from, style.sourceRange().startPos());
            from = end.isTracked() ? end.endPos() : html.length();
        }
        return out.append(html, from, html.length()).toString();
    }

    static List<String> w3Template(String path, String content) {
        List<String> out = new ArrayList<>();
        String html = withoutComments(content);
        colorCodes(html, path, out);
        Matcher style = Pattern.compile("(?<![\\w-])(?:(?:data-)?th[:-])?style\\s*=\\s*\"([^\"]*)\"")
                .matcher(html);
        while (style.find()) {
            namedColors(style.group(1).replaceAll("\\$\\{[^}]*}", " "), path, out);
        }
        return out;
    }

    /** W-5 ①: {@code brand/} 주소 글자는 {@link #BRAND_FRAGMENTS}에만 있다. */
    static List<String> w5(String path, String content) {
        List<String> out = new ArrayList<>();
        if (!BRAND_FRAGMENTS.contains(path) && withoutComments(content).contains("brand/")) {
            out.add(at(W5, path + " (brand/ 주소는 " + BRAND_FRAGMENTS + "에만)"));
        }
        return out;
    }

    // ── CSS 검사 ──────────────────────────────────────────────

    /**
     * CSS 규칙 하나: 선택자(또는 선언을 담는 @규칙 머리), 선언 블록, 바로 감싼 @규칙 머리(없으면 빈 글자). {@code @media}·{@code
     * @supports}·{@code @layer}·{@code @container} 등 규칙을 담는 @규칙은 안으로 들어가 읽는다.
     */
    record CssRule(String selector, String body, String media) {}

    static List<CssRule> rules(String css) {
        List<CssRule> out = new ArrayList<>();
        parse(CSS_COMMENT.matcher(css).replaceAll(""), "", out);
        return out;
    }

    private static void parse(String css, String media, List<CssRule> out) {
        int i = 0;
        while (true) {
            int open = css.indexOf('{', i);
            if (open < 0) {
                return;
            }
            String prelude = css.substring(i, open);
            prelude = prelude.substring(prelude.lastIndexOf(';') + 1).trim();
            int depth = 0;
            int close = open;
            for (; close < css.length(); close++) {
                if (css.charAt(close) == '{') {
                    depth++;
                } else if (css.charAt(close) == '}' && --depth == 0) {
                    break;
                }
            }
            String body = css.substring(open + 1, Math.min(close, css.length()));
            if (prelude.startsWith("@") && !DECLARATION_AT_RULE.matcher(prelude).lookingAt()) {
                parse(body, prelude, out);
            } else {
                out.add(new CssRule(prelude, body, media));
            }
            i = close + 1;
        }
    }

    static List<String> selectors(CssRule rule) {
        return ExpressionRule.splitTopLevel(rule.selector(), ',').stream()
                .map(String::trim)
                .toList();
    }

    static List<String> fs5Css(String path, String css) {
        List<String> out = new ArrayList<>();
        for (CssRule rule : rules(css)) {
            if (rule.body().contains("!important")) {
                out.add(at(FS5, path + " (" + rule.selector() + " !important)"));
            }
            if (rule.selector().startsWith("@")) {
                continue;
            }
            for (String selector : selectors(rule)) {
                if (selector.replaceAll("\\[[^]]*]", "").contains("#")) {
                    out.add(at(FS5, path + " (id 선택자 " + selector + ")"));
                }
                boolean hasClass = selector.replaceAll("\\[[^]]*]", "").contains(".");
                if (path.equals("base.css") && hasClass) {
                    out.add(at(FS5_SPLIT, path + " (" + selector + ")"));
                }
                if (path.equals("site.css") && (!hasClass || selector.contains(":root"))) {
                    out.add(at(FS5_SPLIT, path + " (" + selector + ")"));
                }
            }
        }
        return out;
    }

    static List<String> w1Css(String path, String css) {
        List<String> out = new ArrayList<>();
        if (CSS_EXTERNAL.matcher(CSS_COMMENT.matcher(css).replaceAll("")).find()) {
            out.add(at(W1, path + " (url()·@import)"));
        }
        return out;
    }

    static List<String> w3Css(String path, String css) {
        List<String> out = new ArrayList<>();
        if (path.equals(TOKEN_FILE)) {
            for (CssRule rule : rules(css)) {
                if (!rule.selector().equals(":root") || !rule.media().isEmpty()) {
                    out.add(at(W3, path + " (" + rule.selector() + ": :root의 --admin-… 선언만)"));
                }
                for (String decl : rule.body().split(";", -1)) {
                    if (!decl.isBlank() && !decl.trim().matches("--admin-[a-z0-9-]+\\s*:\\s*[^:]+")) {
                        out.add(at(W3, path + " (" + decl.trim() + ": :root의 --admin-… 선언만)"));
                    }
                }
            }
            return out;
        }
        String code =
                CssColorRules.withoutTranslucentTokens(CSS_COMMENT.matcher(css).replaceAll(""));
        colorCodes(code, path, out);
        namedColors(code, path, out);
        return out;
    }

    private static void colorCodes(String code, String path, List<String> out) {
        HEX_COLOR.matcher(code).results().forEach(r -> out.add(at(W3, path + " (" + r.group() + ")")));
        COLOR_FUNCTION.matcher(code).results().forEach(r -> out.add(at(W3, path + " (" + r.group() + "…)")));
    }

    private static void namedColors(String declarations, String path, List<String> out) {
        Matcher m = DECLARATION.matcher(declarations);
        while (m.find()) {
            String property = m.group(1).toLowerCase(Locale.ROOT);
            if (property.startsWith("--") || !COLOR_PROPERTY.matcher(property).matches()) {
                continue;
            }
            String value = CssColorRules.withoutGradientNames(m.group(2)).replaceAll("var\\(--[a-zA-Z0-9-]+\\)", " ");
            for (String word : value.toLowerCase(Locale.ROOT).split("[^a-z]+", -1)) {
                if (!word.isEmpty() && !NOT_COLOR_WORDS.contains(word)) {
                    out.add(at(W3, path + " (" + property + ": " + m.group(2).trim() + ")"));
                    break;
                }
            }
        }
    }
}
