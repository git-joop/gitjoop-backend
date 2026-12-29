package com.gitjoop.web.rules;

import java.io.IOException;
import java.io.StringReader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import javax.xml.parsers.DocumentBuilder;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.parsers.ParserConfigurationException;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Attribute;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.springframework.http.MediaType;
import org.springframework.validation.BindingResult;
import org.xml.sax.InputSource;
import org.xml.sax.SAXException;

/**
 * 렌더링 결과 검사 (06-code-rules.md §4 R-1~R-7, W-4, W-5, FS-2). 그린 HTML·텍스트를 받아 위반 메시지 목록을 돌려준다. 메시지는
 * {@code [R-n] {페이지·메일 이름}: {무엇이 틀렸나}. {고칠 방법}. (design/06-code-rules.md R-n)} 모양이다. R-8(내부 링크)은 MockMvc로
 * 불러야 해서 {@link RenderedPagesTest}가 본다.
 */
final class RenderedChecks {

    static final Pattern LEFTOVER = Pattern.compile("\\bnull\\b|Optional\\[|\\?\\?|\\$\\{|\\[\\[");
    /** 원문을 그대로 보여주는 {@code <pre>} 안: JSON의 null은 정상 값이라 null만 빼고 본다(gitjoop-docs#141). */
    static final Pattern LEFTOVER_IN_PRE = Pattern.compile("Optional\\[|\\?\\?|\\$\\{|\\[\\[");

    static final Set<String> HIDDEN_INPUTS = Set.of("hidden", "submit", "button", "reset", "image");
    static final String VIEW_PACKAGE = "com.gitjoop.core.view";

    private RenderedChecks() {}

    static String message(String id, String name, String what, String how) {
        return "[" + id + "] " + name + ": " + what + ". " + how + ". (design/06-code-rules.md " + id + ")";
    }

    /** 그림 경로의 규칙 자리: 06 §4 R-1~R-8 표 아래 그림 경로 줄(gitjoop-docs#182). */
    static final String IMAGE_RULE = "R-1~R-8";

    static final Set<String> IMAGE_TYPES = Set.of("image/png", "image/jpeg");

    /** 그림을 주는 웹 경로: HTML 검사 대신 상태 200, Content-Type이 image/png·image/jpeg 중 하나, 본문이 비지 않음. */
    static List<String> image(String name, int status, String contentType, String body) {
        List<String> out = new ArrayList<>();
        if (status != 200) {
            out.add(message(IMAGE_RULE, name, "그림 경로의 상태가 " + status + "입니다", "샘플 데이터로 200을 주세요"));
        }
        String type = contentType == null
                ? ""
                : contentType.toLowerCase(Locale.ROOT).replaceFirst(";.*", "").trim();
        if (!IMAGE_TYPES.contains(type)) {
            out.add(message(
                    IMAGE_RULE, name, "그림 경로의 Content-Type이 " + contentType + "입니다", "image/png나 image/jpeg로 주세요"));
        }
        if (body == null || body.isEmpty()) {
            out.add(message(IMAGE_RULE, name, "그림 경로의 본문이 비었습니다", "그림 바이트를 주세요"));
        }
        return out;
    }

    /** HTML 경로(PAGE)로 적은 경로가 그림을 주면 실패한다. 그림 경로는 ROUTES에 IMAGE로 적는다. */
    static List<String> notImage(String name, String contentType) {
        if (contentType != null && contentType.toLowerCase(Locale.ROOT).startsWith("image/")) {
            return List.of(message(
                    IMAGE_RULE,
                    name,
                    "HTML 경로로 적었는데 그림(" + contentType + ")을 줍니다",
                    "그림을 주는 경로는 RenderedPagesTest.ROUTES에 Kind.IMAGE로 적으세요"));
        }
        return List.of();
    }

    /** 검색 로봇이 읽는 경로의 Content-Type (02-architecture.md §6.2 표). */
    static final Map<String, MediaType> CRAWLER_TYPES = Map.of(
            "/sitemap.xml", MediaType.parseMediaType("application/xml;charset=UTF-8"),
            "/robots.txt", MediaType.parseMediaType("text/plain;charset=UTF-8"));

    /** 검색 로봇이 읽는 경로: HTML 검사 대신 상태 200, Content-Type이 표와 같음, 본문이 비지 않음, XML이면 XML로 읽힘. */
    static List<String> crawler(String name, String route, int status, String contentType, String body) {
        List<String> out = new ArrayList<>();
        if (status != 200) {
            out.add(message(IMAGE_RULE, name, "검색 로봇 경로의 상태가 " + status + "입니다", "샘플 데이터로 200을 주세요"));
        }
        MediaType expected = CRAWLER_TYPES.get(route);
        if (expected == null || contentType == null || !expected.equals(MediaType.parseMediaType(contentType))) {
            out.add(message(
                    IMAGE_RULE,
                    name,
                    "검색 로봇 경로의 Content-Type이 " + contentType + "입니다",
                    "02-architecture.md §6.2 표의 " + expected + "로 주세요"));
        }
        if (body == null || body.isBlank()) {
            out.add(message(IMAGE_RULE, name, "검색 로봇 경로의 본문이 비었습니다", "사이트맵이나 robots.txt 내용을 주세요"));
        } else if (MediaType.APPLICATION_XML.isCompatibleWith(expected) && !isXml(body)) {
            out.add(message(IMAGE_RULE, name, "사이트맵이 XML로 읽히지 않습니다", "XMLStreamWriter로 만드세요"));
        }
        return out;
    }

    private static boolean isXml(String body) {
        try {
            DocumentBuilder builder =
                    DocumentBuilderFactory.newDefaultInstance().newDocumentBuilder();
            builder.setErrorHandler(null);
            builder.parse(new InputSource(new StringReader(body)));
            return true;
        } catch (SAXException e) {
            return false;
        } catch (ParserConfigurationException | IOException e) {
            throw new IllegalStateException(e);
        }
    }

    private static boolean namedImage(Element e) {
        return e.attr("role").equals("img") && !e.attr("aria-label").isBlank();
    }

    /** W-4 그림 묶음: 이름 있는 group이고, 숨기지 않은 그림이 1개 이상이며 모두 이름이 있고, 그림 밖에 숨기지 않은 도형·글자가 없다. */
    private static boolean imageGroup(Element svg) {
        if (!svg.attr("role").equals("group") || svg.attr("aria-label").isBlank()) {
            return false;
        }
        List<Element> visible = svg.select("*").stream()
                .filter(e -> !e.equals(svg) && !within(svg, e, "aria-hidden", "true"))
                .toList();
        List<Element> images =
                visible.stream().filter(e -> e.attr("role").equals("img")).toList();
        return !images.isEmpty()
                && images.stream().allMatch(RenderedChecks::namedImage)
                && visible.stream().filter(e -> e.children().isEmpty()).allMatch(e -> within(svg, e, "role", "img"));
    }

    /** {@code svg} 안에서 {@code e} 자신이나 조상의 {@code key} 속성이 {@code value}인지. */
    private static boolean within(Element svg, Element e, String key, String value) {
        for (Element at = e; at != null && !at.equals(svg); at = at.parent()) {
            if (at.attr(key).equals(value)) {
                return true;
            }
        }
        return false;
    }

    /** 웹 페이지 HTML: R-1~R-7(R-4는 W-4). */
    static List<String> page(String name, String html) {
        Document doc = Jsoup.parse(html);
        List<String> out = new ArrayList<>();
        int h1 = doc.select("h1").size();
        if (h1 != 1) {
            out.add(message("R-1", name, "<h1>이 " + h1 + "개입니다", "페이지마다 <h1>을 정확히 1개 두세요"));
        }
        out.addAll(langAndTitle(name, doc));
        for (Element img : doc.select("img")) {
            if (!img.hasAttr("alt")) {
                out.add(message(
                        "R-4",
                        name,
                        "<img src=\"" + img.attr("src") + "\">에 alt가 없습니다",
                        "[W-4] <img>에 alt를" + " 다세요. 꾸밈 그림이면 alt=\"\"입니다"));
            }
        }
        for (Element svg : doc.select("svg")) {
            if (!svg.attr("aria-hidden").equals("true") && !namedImage(svg) && !imageGroup(svg)) {
                out.add(message(
                        "R-4",
                        name,
                        "인라인 <svg>에 대체 글이 없습니다",
                        "[W-4] role=\"img\"와 aria-label, 또는 aria-hidden=\"true\"를 다세요. 그림이 여럿이면 role=\"group\"과 aria-label을"
                                + " 달고, 안의 요소는 모두 이름 있는 role=\"img\"나 aria-hidden=\"true\" 안에 두세요"));
            }
        }
        for (Element input : doc.select("input, select, textarea")) {
            if (input.tagName().equals("input")
                    && HIDDEN_INPUTS.contains(input.attr("type").toLowerCase(Locale.ROOT))) {
                continue;
            }
            String id = input.id();
            boolean labelled =
                    (!id.isEmpty() && !doc.select("label[for=" + id + "]").isEmpty())
                            || !input.parents().select("label").isEmpty()
                            || !input.attr("aria-label").isBlank();
            if (!labelled) {
                String field = input.hasAttr("name") ? input.attr("name") : input.tagName();
                out.add(message(
                        "R-5",
                        name,
                        "입력칸 " + field + "에 label이 없습니다",
                        "<label for=\"" + (id.isEmpty() ? field : id) + "\">을 다세요"));
            }
        }
        out.addAll(resources(name, doc, null));
        out.addAll(brand(name, doc, null));
        out.addAll(leftovers(name, doc));
        return out;
    }

    /** 메일 HTML(웹이 내주는 메일 미리보기 등): R-2, R-3, R-6(메일 그림 예외), R-7. */
    static List<String> mail(String name, String html, String publicBaseUrl) {
        Document doc = Jsoup.parse(html);
        List<String> out = new ArrayList<>(langAndTitle(name, doc));
        out.addAll(resources(name, doc, publicBaseUrl));
        out.addAll(brand(name, doc, publicBaseUrl));
        out.addAll(leftovers(name, doc));
        return out;
    }

    static final Path STATIC = TemplateRules.STATIC;
    static final String W5_HOW = TemplateRules.W5
            .substring("[W-5] ".length(), TemplateRules.W5.length() - " (design/06-code-rules.md W-5)".length())
            .replaceFirst("\\.$", "");

    /**
     * W-5 ②③: {@code <img>}·{@code <link>}·{@code <source>}가 가리키는 {@code /brand/} 파일이 {@code static/brand/}에 있고, 웹
     * 페이지({@code publicBaseUrl}이 없음)의 {@code <img>}·{@code <source>}는 {@code /brand/svg/…svg}만 부른다. 메일은 공개 기준 주소를
     * 떼고 본다.
     */
    static List<String> brand(String name, Document doc, String publicBaseUrl) {
        List<String> out = new ArrayList<>();
        for (Element e : doc.select("img, link, source")) {
            for (String url : addresses(e)) {
                String path = publicBaseUrl != null && url.startsWith(publicBaseUrl)
                        ? url.substring(publicBaseUrl.length())
                        : url;
                path = path.replaceFirst("[?#].*", "");
                if (!path.startsWith("/brand/")) {
                    continue;
                }
                if (path.contains("..") || !Files.isRegularFile(STATIC.resolve(path.substring(1)))) {
                    out.add(message(
                            "W-5", name, "<" + e.tagName() + ">가 부르는 " + path + " 파일이 static/brand/에 없습니다", W5_HOW));
                }
                if (publicBaseUrl == null && !e.tagName().equals("link") && !path.matches("/brand/svg/[^/]+\\.svg")) {
                    out.add(message(
                            "W-5", name, "웹 <" + e.tagName() + ">가 " + path + "를 부릅니다(/brand/svg/…svg가 아님)", W5_HOW));
                }
            }
        }
        return out;
    }

    /** {@code href}·{@code src}의 주소와 {@code srcset}에 쉼표로 이은 후보마다의 주소(뒤의 {@code 2x}·{@code 640w}는 뺌). */
    static List<String> addresses(Element e) {
        List<String> out = new ArrayList<>();
        for (String key : List.of("href", "src")) {
            if (e.hasAttr(key)) {
                out.add(e.attr(key).trim());
            }
        }
        for (String candidate : e.attr("srcset").split(",", -1)) {
            if (!candidate.isBlank()) {
                out.add(candidate.trim().split("\\s+", -1)[0]);
            }
        }
        return out;
    }

    /** 메일 텍스트: R-7. */
    static List<String> text(String name, String text) {
        return text(name, text, LEFTOVER);
    }

    static List<String> text(String name, String text, Pattern leftover) {
        List<String> out = new ArrayList<>();
        leftover.matcher(text).results().forEach(r -> {
            String around = text.substring(Math.max(0, r.start() - 20), Math.min(text.length(), r.end() + 20))
                    .replaceAll("\\s+", " ");
            out.add(message(
                    "R-7",
                    name,
                    "글자에 '" + r.group() + "'이 보입니다(…" + around + "…)",
                    "값이 없으면 감추고 서버 화면 데이터에 빈 값 대신 표시용 글자를 넣으세요"));
        });
        return out;
    }

    /** R-9 낱말이 없는 아카이브 링크 문구와 그 경로(04-ui-design.md §8.3 "링크 문구와 주소" 표). */
    static final Map<String, String> ARCHIVE_LINK_TABLE = Map.of("계속 받을래요", "/archive");

    static final Pattern URL_IN_TEXT = Pattern.compile("https?://\\S+");

    /** R-9: 링크 글자에 '지난 메일'·'날짜별 소개'가 있으면 /archive/dates, 아니고 '아카이브'가 있으면 /archive, 표의 문구는 표의 경로. */
    static List<String> archiveLinks(String name, String html, String publicBaseUrl) {
        List<String> out = new ArrayList<>();
        for (Element a : Jsoup.parse(html).select("a[href]")) {
            String label = linkLabel(a);
            String path = archivePath(a.attr("href"), publicBaseUrl);
            String expected = expectedArchivePath(label);
            if (expected != null && !expected.equals(path)) {
                out.add(archiveMessage(name, label, path));
            }
        }
        return out;
    }

    /** R-9 메일 텍스트: '지난 메일'이 있는 줄의 주소 경로가 /archive/dates다. */
    static List<String> archiveText(String name, String text, String publicBaseUrl) {
        List<String> out = new ArrayList<>();
        for (String line : text.lines().toList()) {
            if (!line.contains("지난 메일")) {
                continue;
            }
            URL_IN_TEXT.matcher(line).results().forEach(r -> {
                String path = archivePath(r.group(), publicBaseUrl);
                if (!path.equals("/archive/dates")) {
                    out.add(archiveMessage(name, line.trim(), path));
                }
            });
        }
        return out;
    }

    static String linkLabel(Element a) {
        return a.text().replaceAll("\\s+", " ").trim();
    }

    static String archivePath(String href, String publicBaseUrl) {
        String path =
                publicBaseUrl != null && href.startsWith(publicBaseUrl) ? href.substring(publicBaseUrl.length()) : href;
        return path.replaceFirst("[?#].*", "");
    }

    static String expectedArchivePath(String label) {
        if (label.contains("지난 메일") || label.contains("날짜별 소개")) {
            return "/archive/dates";
        }
        if (label.contains("아카이브")) {
            return "/archive";
        }
        return ARCHIVE_LINK_TABLE.get(label);
    }

    static String archiveMessage(String name, String label, String path) {
        return message(
                "R-9",
                name,
                "링크 '" + label + "'가 " + path + "로 갑니다",
                "'지난 메일'·'날짜별 소개'는 /archive/dates, '아카이브'는 /archive로 보내세요");
    }

    /** R-10: 그린 HTML에 {@code src} 없는 {@code <script>}와 이름이 {@code on}으로 시작하는 속성이 없다(바깥 글자가 이스케이프되지 않은 흔적). */
    static List<String> escaped(String name, String html) {
        List<String> out = new ArrayList<>();
        Document doc = Jsoup.parse(html);
        out.addAll(Collections.nCopies(doc.select("script:not([src])").size(), escapeMessage(name, "<script>")));
        for (Element e : doc.getAllElements()) {
            for (Attribute a : e.attributes()) {
                if (a.getKey().toLowerCase(Locale.ROOT).startsWith("on")) {
                    out.add(escapeMessage(name, "<" + e.tagName() + " " + a.getKey() + ">"));
                }
            }
        }
        return out;
    }

    static String escapeMessage(String name, String element) {
        return message("R-10", name, "바깥 글자가 이스케이프되지 않아 " + element + "가 생겼습니다", "th:text로 내세요");
    }

    /** R-12: "모노레포"를 뺀 "레포"(DEC-56). */
    static final Pattern OLD_WORD = Pattern.compile("(?<!모노)레포");

    /**
     * R-12: 보이는 글자(화면 글자, {@code <title>}, {@code meta[name=description]}, {@code alt}, {@code placeholder}, {@code
     * aria-label})에 "레포"가 없다. 원문을 그대로 보여 주는 {@code <pre>} 안은 보지 않는다.
     */
    static List<String> wording(String name, String html) {
        return visibleTexts(html).stream()
                .flatMap(t -> wordingText(name, t).stream())
                .toList();
    }

    static List<String> visibleTexts(String html) {
        Document doc = Jsoup.parse(html);
        doc.select("pre").remove();
        List<String> texts = new ArrayList<>(List.of(doc.title(), doc.body().text()));
        doc.select("meta[name=description]").forEach(e -> texts.add(e.attr("content")));
        for (String key : List.of("alt", "placeholder", "aria-label")) {
            texts.addAll(doc.select("[" + key + "]").eachAttr(key));
        }
        return texts;
    }

    /** R-12: 메일 텍스트·제목·미리보기 문구, 알림 글, 안내 문구. */
    static List<String> wordingText(String name, String text) {
        List<String> out = new ArrayList<>();
        OLD_WORD.matcher(text).results().forEach(r -> {
            String around = text.substring(Math.max(0, r.start() - 20), Math.min(text.length(), r.end() + 20))
                    .replaceAll("\\s+", " ");
            out.add(message("R-12", name, "보이는 글자에 \"레포\"가 있습니다(" + around + ")", "\"저장소\"로 쓰세요"));
        });
        return out;
    }

    /** R-11 기준인 W1 꼬리말의 링크(문구, 경로) 차례(04-ui-design.md §7.0). */
    static final List<String> FOOTER_LINKS = List.of(
            "저장소 아카이브 /archive", "날짜별 소개 /archive/dates", "구독하기 /subscribe", "문의하기 /contact", "개인정보 처리방침 /privacy");

    /** R-11: 화면의 {@code footer.site-footer}가 정확히 1개이고 그 {@code outerHtml}이 기준(W1) 꼬리말과 같다. */
    static List<String> footer(String name, String html, String expectedFooter) {
        var footers = Jsoup.parse(html).select("footer.site-footer");
        if (footers.size() != 1) {
            return List.of(footerMessage(name, "꼬리말 " + footers.size() + "개"));
        }
        String actual = footers.getFirst().outerHtml();
        if (actual.equals(expectedFooter)) {
            return List.of();
        }
        return List.of(footerMessage(name, footerDifference(actual, expectedFooter)));
    }

    /** R-11 기준: W1 꼬리말이 1개이고 그 링크가 {@link #FOOTER_LINKS} 차례다. */
    static List<String> footerLinks(String name, String html) {
        var footers = Jsoup.parse(html).select("footer.site-footer");
        if (footers.size() != 1) {
            return List.of(footerMessage(name, "꼬리말 " + footers.size() + "개"));
        }
        List<String> links = links(footers.getFirst());
        if (links.equals(FOOTER_LINKS)) {
            return List.of();
        }
        return List.of(footerMessage(name, "링크 " + links + ", 04 §7.0은 " + FOOTER_LINKS));
    }

    static String footerHtml(String html) {
        Element footer = Jsoup.parse(html).selectFirst("footer.site-footer");
        return footer == null ? "" : footer.outerHtml();
    }

    private static List<String> links(Element footer) {
        return footer.select("a").stream()
                .map(a -> linkLabel(a) + " " + a.attr("href"))
                .toList();
    }

    private static String footerDifference(String actual, String expected) {
        List<String> actualLinks = links(Jsoup.parse(actual).body());
        List<String> expectedLinks = links(Jsoup.parse(expected).body());
        for (int i = 0; i < Math.max(actualLinks.size(), expectedLinks.size()); i++) {
            String a = i < actualLinks.size() ? actualLinks.get(i) : "없음";
            String e = i < expectedLinks.size() ? expectedLinks.get(i) : "없음";
            if (!a.equals(e)) {
                return "링크 " + (i + 1) + "번째가 '" + a + "', 첫 화면은 '" + e + "'";
            }
        }
        List<String> actualLines = actual.lines().map(String::trim).toList();
        List<String> expectedLines = expected.lines().map(String::trim).toList();
        for (int i = 0; i < Math.max(actualLines.size(), expectedLines.size()); i++) {
            String a = i < actualLines.size() ? actualLines.get(i) : "없음";
            String e = i < expectedLines.size() ? expectedLines.get(i) : "없음";
            if (!a.equals(e)) {
                return "'" + a + "', 첫 화면은 '" + e + "'";
            }
        }
        return "공백이 다름";
    }

    private static String footerMessage(String name, String difference) {
        return message(
                "R-11", name, "꼬리말이 첫 화면과 다릅니다(" + difference + ")", "꼬리말은 fragments/footer 조각을 th:replace로 넣으세요");
    }

    private static List<String> langAndTitle(String name, Document doc) {
        List<String> out = new ArrayList<>();
        Element html = doc.selectFirst("html");
        if (html == null || !html.attr("lang").equals("ko")) {
            out.add(message("R-2", name, "<html lang=\"ko\">가 아닙니다", "<html lang=\"ko\">로 쓰세요"));
        }
        if (doc.title().isBlank()) {
            out.add(message("R-3", name, "<title>이 비었습니다", "meta.title(메일은 제목)을 <title>에 넣으세요"));
        }
        return out;
    }

    /**
     * R-6: 불러오는 자원이 앱 안 주소다. {@code publicBaseUrl}이 있으면(메일) 공개 기준 주소의 PNG 그림만 허용한다(M-2). {@code
     * link[rel=canonical]}은 불러오는 자원이 아니라 보지 않는다.
     */
    private static List<String> resources(String name, Document doc, String publicBaseUrl) {
        List<String> out = new ArrayList<>();
        for (Element e : doc.select(
                "link[href]:not([rel=canonical]), script[src], img[src], source[src], source[srcset], iframe[src]")) {
            String url = e.hasAttr("href") ? e.attr("href") : e.hasAttr("src") ? e.attr("src") : e.attr("srcset");
            boolean internal = (url.startsWith("/") && !url.startsWith("//")) || url.startsWith("data:");
            boolean mailImage = publicBaseUrl != null
                    && e.tagName().equals("img")
                    && url.startsWith(publicBaseUrl + "/brand/png/")
                    && url.endsWith(".png");
            if (publicBaseUrl != null ? !mailImage : !internal) {
                out.add(message(
                        "R-6",
                        name,
                        "<" + e.tagName() + ">가 " + url + "를 불러옵니다",
                        "[W-1] 파일을 web의 static/에 두고" + " @{/…}로 부르세요(메일 그림은 공개 기준 주소의 /brand/png/ PNG)"));
            }
        }
        return out;
    }

    /** R-7: 화면 글자와 사람이 읽는 속성 값에 null·Optional[·??·${·[[가 없다. {@code <pre>} 안에서는 null만 보지 않는다(gitjoop-docs#141). */
    private static List<String> leftovers(String name, Document doc) {
        List<String> out = new ArrayList<>();
        List<String> texts = new ArrayList<>();
        texts.add(doc.title());
        Element body = doc.body().clone();
        body.select("pre").remove();
        texts.add(body.text());
        for (Element e : doc.getAllElements()) {
            for (Attribute a : e.attributes()) {
                if (List.of("alt", "title", "aria-label", "placeholder", "value", "content")
                        .contains(a.getKey())) {
                    texts.add(a.getValue());
                }
            }
        }
        for (String t : texts) {
            out.addAll(text(name, t));
        }
        for (Element pre : doc.select("pre")) {
            out.addAll(text(name, pre.wholeText(), LEFTOVER_IN_PRE));
        }
        return out;
    }

    /**
     * FS-2: 모델 값은 {@code com.gitjoop.core.view..}의 record·enum, {@code String}, 불리언·숫자, 그것들의 {@code List}·{@code Set}만.
     * Spring이 넣는 {@code BindingResult} 칸은 모델 값이 아니다.
     */
    static List<String> modelTypes(String name, Map<String, Object> model) {
        List<String> out = new ArrayList<>();
        model.forEach((key, value) -> {
            if (key.startsWith(BindingResult.MODEL_KEY_PREFIX)) {
                return;
            }
            String bad = badType(value);
            if (bad != null) {
                out.add("[FS-2] 모델에는 core.view의 record만 넣습니다. 엔티티를 넘기지 말고 서비스가 view record를 만들게 하세요."
                        + " (design/06-code-rules.md FS-2) 위치: " + name + " 모델 '" + key + "' = " + bad);
            }
        });
        return out;
    }

    private static String badType(Object value) {
        if (value == null || value instanceof String || value instanceof Boolean || value instanceof Number) {
            return null;
        }
        if (value instanceof Collection<?> items && (value instanceof List<?> || value instanceof Set<?>)) {
            for (Object item : items) {
                String bad = badType(item);
                if (bad != null) {
                    return bad;
                }
            }
            return null;
        }
        Class<?> type = value instanceof Enum<?> constant ? constant.getDeclaringClass() : value.getClass();
        boolean view = type.getPackageName().startsWith(VIEW_PACKAGE) && (type.isRecord() || type.isEnum());
        return view ? null : type.getName();
    }
}
