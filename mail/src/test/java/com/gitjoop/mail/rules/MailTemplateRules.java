package com.gitjoop.mail.rules;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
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
 * 메일 템플릿 검사 (06-code-rules.md §4: FS-1, FS-3, FS-4, FS-6, FS-7, W-1, W-2, W-3, W-5, M-1). 검사마다 파일 하나({@code
 * templates/} 아래 경로)와 그 내용을 받아 위반 메시지 목록을 돌려준다.
 */
final class MailTemplateRules {

    static final Path TEMPLATES = Path.of("src/main/resources/templates");
    static final Path MAIL = TEMPLATES.resolve("mail");

    static final String FS3 = "[FS-3] 페이지는 공통 head·header·footer 조각을 쓰고 pages/·fragments/·error/·admin/에만 둡니다."
            + " (design/06-code-rules.md FS-3)";
    static final String FS4 = "[FS-4] 부품은 fragments/의 조각 하나로 만들고 페이지는 th:replace로 부릅니다. (design/06-code-rules.md FS-4)";
    static final String FS6 = "[FS-6] 메일 style의 색은 theme.light['토큰']으로 넣습니다. (design/06-code-rules.md FS-6)";
    static final String FS7 = "[FS-7] 스크립트는 static/의 .js 파일로 두고 src로 부르세요. 인라인 script·on… 속성은 쓰지 않습니다."
            + " (design/06-code-rules.md FS-7)";
    static final String W1 = "[W-1] 바깥 주소에서 script·CSS·글꼴·그림을 불러오지 않습니다. 파일을 web의 static/에 두고 @{/…}로 부르세요."
            + " (design/06-code-rules.md W-1)";
    static final String W2 =
            "[W-2] th:utext 대신 th:text를 쓰세요. 꾸밈은 서버가 조각(InlineSpan)으로 나눠 줍니다." + " (design/06-code-rules.md W-2)";
    static final String SELF_CLOSED = " (<style>·<script>·<textarea>·<title>은 />로 닫지 않습니다)";
    static final Pattern UNESCAPED_INLINE = Pattern.compile("\\[\\(");
    static final String W3 = "[W-3] 색 값은 theme.yml(관리 화면은 admin/admin-tokens.css)에만 둡니다. CSS는 var(--토큰),"
            + " 메일은 theme.light['토큰']을 쓰세요. (design/06-code-rules.md W-3)";
    static final String M1 =
            "[M-1] 메일에는 SVG·웹 글꼴·<style>·<link>를 쓰지 않습니다. 그림은 PNG, 스타일은 인라인입니다." + " (design/06-code-rules.md M-1)";

    static final String W5 = "[W-5] 브랜드 그림 주소는 fragments/mascot.html·scene.html·로고 조각·head 조각(메일은 메일 그림 조각)에서만 만들고,"
            + " 페이지는 자리 이름만 넘깁니다. 파일은 static/brand/에 있어야 하고, 웹 그림은 /brand/svg/의 SVG입니다."
            + " (design/06-code-rules.md W-5)";
    /** W-5: {@code brand/} 주소를 만들어도 되는 메일 그림 조각(로고·땅굴 그림·순위 옆 표정). FE-029가 한 파일로 골랐다. */
    static final Set<String> BRAND_FRAGMENTS = Set.of("mail/fragments/images.html");

    static final Pattern COMMENT = Pattern.compile("(?s)<!--.*?-->");
    static final Pattern HEX_COLOR = Pattern.compile("#[0-9a-fA-F]{3,8}(?![0-9a-zA-Z_-])");
    static final Pattern COLOR_FUNCTION =
            Pattern.compile("\\b(rgba?|hsla?|hwb|lab|lch|oklab|oklch|color)\\(", Pattern.CASE_INSENSITIVE);
    static final Pattern STYLE = Pattern.compile("(?<![\\w-])(?:(?:data-)?th[:-])?style\\s*=\\s*\"([^\"]*)\"");
    static final Pattern COLOR_PROPERTY =
            Pattern.compile("color|background(-color)?|border(-(top|right|bottom|left))?(-color)?|outline(-color)?"
                    + "|text-decoration(-color)?|fill|stroke|caret-color|accent-color|box-shadow|text-shadow");
    static final String TOKEN = "theme\\.light\\[(?:'[a-z0-9-]+'|[a-zA-Z_][\\w.]*)]";
    static final Pattern THEME_COLOR = Pattern.compile("\\$\\{\\s*" + TOKEN + "\\s*(\\?:\\s*" + TOKEN + "\\s*)?}");
    static final Set<String> NOT_COLOR_WORDS = Set.of(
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
            "auto");
    static final Pattern EXTERNAL = Pattern.compile("^\\s*(@\\{\\s*)?'?(https?:)?//", Pattern.CASE_INSENSITIVE);
    static final Pattern CSS_EXTERNAL =
            Pattern.compile("url\\(\\s*['\"]?(https?:)?//|@import", Pattern.CASE_INSENSITIVE);
    static final Pattern M1_FORBIDDEN = Pattern.compile(
            "<svg[\\s>]|\\.svg\\b|@font-face|\\.(woff2?|ttf|otf|eot)\\b|<style[\\s>]|<link[\\s>]|<script[\\s>]",
            Pattern.CASE_INSENSITIVE);

    private MailTemplateRules() {}

    /** {@code templates/} 아래 모든 메일 템플릿의 상대 경로 ({@code mail/…}). */
    static List<String> templates() {
        try (Stream<Path> files = Files.walk(MAIL)) {
            return files.filter(Files::isRegularFile)
                    .map(p -> TEMPLATES.relativize(p).toString().replace('\\', '/'))
                    .sorted()
                    .toList();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    static String template(String path) {
        try {
            return Files.readString(TEMPLATES.resolve(path));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    static boolean html(String path) {
        return path.endsWith(".html");
    }

    static String withoutComments(String template) {
        return COMMENT.matcher(template).replaceAll("");
    }

    static String at(String message, String where) {
        return message + " 위치: " + where;
    }

    static List<String> fs1(String path, String content) {
        return ExpressionRule.violations(path, content);
    }

    static List<String> fs3(String path, String content) {
        List<String> out = new ArrayList<>();
        if (!path.matches("mail/[^/]+|mail/fragments/[^/]+")) {
            out.add(at(FS3, path + " (메일 템플릿은 mail/과 mail/fragments/에만)"));
        }
        return out;
    }

    static List<String> fs4(String path, String content) {
        List<String> out = new ArrayList<>();
        if (!path.startsWith("mail/fragments/") && withoutComments(content).contains("th:fragment=")) {
            out.add(at(FS4, path + " (th:fragment는 mail/fragments/에만)"));
        }
        return out;
    }

    static List<String> fs6(String path, String content) {
        List<String> out = new ArrayList<>();
        Matcher style = STYLE.matcher(withoutComments(content));
        while (style.find()) {
            for (String declaration : style.group(1).replace("|", "").split(";", -1)) {
                int colon = declaration.indexOf(':');
                if (colon < 0) {
                    continue;
                }
                String property = declaration.substring(0, colon).trim().toLowerCase(Locale.ROOT);
                if (!COLOR_PROPERTY.matcher(property).matches()) {
                    continue;
                }
                String value =
                        THEME_COLOR.matcher(declaration.substring(colon + 1)).replaceAll(" ");
                boolean bad = value.contains("${")
                        || value.contains("#")
                        || COLOR_FUNCTION.matcher(value).find();
                for (String word : value.toLowerCase(Locale.ROOT)
                        .replaceAll("[0-9.]+", " ")
                        .split("[^a-z]+", -1)) {
                    bad |= !word.isEmpty() && !NOT_COLOR_WORDS.contains(word);
                }
                if (bad) {
                    out.add(at(FS6, path + " (" + declaration.trim() + ")"));
                }
            }
        }
        return out;
    }

    static List<String> fs7(String path, String content) {
        List<String> out = new ArrayList<>();
        String text = withoutComments(content);
        if (html(path)) {
            Document doc = Jsoup.parse(text);
            for (Element script : doc.select("script")) {
                if (!script.data().isBlank()) {
                    out.add(at(FS7, path + " (인라인 <script>)"));
                }
            }
            for (Element e : doc.getAllElements()) {
                for (Attribute a : e.attributes()) {
                    if (a.getKey()
                            .toLowerCase(Locale.ROOT)
                            .replaceFirst("^(data-)?th[:-]", "")
                            .matches("on[a-z]+")) {
                        out.add(at(FS7, path + " (" + a.getKey() + ")"));
                    }
                }
            }
        }
        if (text.toLowerCase(Locale.ROOT).contains("javascript:")) {
            out.add(at(FS7, path + " (javascript:)"));
        }
        return out;
    }

    static List<String> w1(String path, String content) {
        List<String> out = new ArrayList<>();
        if (!html(path)) {
            return out;
        }
        String text = withoutComments(content);
        for (Element e : Jsoup.parse(text).select("link, script, img, iframe, source, video, audio, embed, object")) {
            for (Attribute a : e.attributes()) {
                String key = a.getKey().replaceFirst("^(data-)?th[:-]", "");
                if (Set.of("src", "href", "srcset", "data", "poster").contains(key)
                        && EXTERNAL.matcher(a.getValue()).find()) {
                    out.add(at(W1, path + " (<" + e.tagName() + " " + a.getKey() + "=\"" + a.getValue() + "\">)"));
                }
            }
        }
        if (CSS_EXTERNAL.matcher(text).find()) {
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
        if (UNESCAPED_INLINE
                .matcher((html(path) ? withoutCssInlineStyles(html) : html))
                .find()) {
            out.add(at(W2, path + " ([(…)]는 <style th:inline=\"css\"> 안에서만)"));
        }
        if (html(path) && selfClosedContentElement(html)) {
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

    static List<String> w3(String path, String content) {
        List<String> out = new ArrayList<>();
        String text = withoutComments(content);
        HEX_COLOR.matcher(text).results().forEach(r -> out.add(at(W3, path + " (" + r.group() + ")")));
        COLOR_FUNCTION.matcher(text).results().forEach(r -> out.add(at(W3, path + " (" + r.group() + "…)")));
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

    static List<String> m1(String path, String content) {
        List<String> out = new ArrayList<>();
        M1_FORBIDDEN
                .matcher(withoutComments(content))
                .results()
                .forEach(r -> out.add(at(M1, path + " (" + r.group() + ")")));
        return out;
    }
}
