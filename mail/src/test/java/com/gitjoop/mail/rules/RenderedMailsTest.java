package com.gitjoop.mail.rules;

import static org.assertj.core.api.Assertions.assertThat;

import com.gitjoop.core.port.AlertType;
import com.gitjoop.core.sample.DigestSamples;
import com.gitjoop.core.theme.ThemeLoader;
import com.gitjoop.core.view.DigestView;
import com.gitjoop.core.view.SiteView;
import com.gitjoop.mail.alert.OperatorAlertContent;
import com.gitjoop.mail.render.MailContentRenderer;
import com.gitjoop.mail.render.MailTemplateRenderer;
import com.gitjoop.mail.render.RenderedMail;
import com.gitjoop.mail.support.MailTestSupport;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.MatchResult;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Attribute;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.core.io.ClassPathResource;

/**
 * 메일 렌더링 결과 검사 (06-code-rules.md §2.1, §4 R-2~R-4·R-6·R-7, M-1, M-2, FS-2). 정기·인증·환영 메일(HTML·텍스트)을
 * 실제 렌더러({@link MailContentRenderer})와 {@link DigestSamples} 가짜 데이터로 그려 jsoup으로 본다. 그린 템플릿 목록이 {@code templates/mail/}의
 * 메일 템플릿 전부와 같은지도 본다(메일이 늘면 실패).
 */
class RenderedMailsTest {

    static final Path MAIL_TEMPLATES = Path.of("src/main/resources/templates/mail");
    static final Pattern LEFTOVER = Pattern.compile("\\bnull\\b|Optional\\[|\\?\\?|\\$\\{|\\[\\[");
    static final Pattern M1_FORBIDDEN = Pattern.compile(
            "<svg[\\s>]|\\.svg\\b|@font-face|<style[\\s>]|<link[\\s>]|<script[\\s>]", Pattern.CASE_INSENSITIVE);
    static final String VIEW_PACKAGE = "com.gitjoop.core.view";

    final SiteView site = MailTestSupport.site();
    final DigestSamples samples = new DigestSamples(site.baseUrl());

    /** 부른 템플릿과 모델을 기록하는 렌더러. */
    static final class RecordingRenderer extends MailTemplateRenderer {
        final Set<String> templates = new TreeSet<>();
        final List<String> modelViolations = new ArrayList<>();

        @Override
        public String render(String template, Map<String, Object> model) {
            templates.add(template);
            modelViolations.addAll(modelTypes(template, model));
            return super.render(template, model);
        }
    }

    record Mail(String name, RenderedMail rendered) {}

    List<Mail> renderAll(RecordingRenderer renderer) {
        MailContentRenderer contents =
                new MailContentRenderer(renderer, site, ThemeLoader.load(new ClassPathResource("theme/theme.yml")));
        String unsubscribe = site.baseUrl() + "/unsubscribe?token=sample";
        List<Mail> out = new ArrayList<>();
        for (String s : List.of("full", "preview", "small", "empty-handed")) {
            out.add(new Mail("정기 메일(" + s + ")", contents.daily(samples.digest(s), unsubscribe)));
        }
        out.add(new Mail("정기 메일(레포 없음)", contents.daily(empty(samples.digestFull()), unsubscribe)));
        out.add(new Mail("인증 메일", contents.verification(site.baseUrl() + "/subscribe/verify?token=sample")));
        out.add(new Mail("환영 메일(최근 날)", contents.welcome(samples.digestFull(), unsubscribe, false)));
        out.add(new Mail("환영 메일(빈손인 날)", contents.welcome(samples.digest("empty-handed"), unsubscribe, false)));
        out.add(new Mail("환영 메일(공개된 날 없음)", contents.welcome(null, unsubscribe, false)));
        out.add(new Mail("환영 메일(미리보기 모드)", contents.welcome(samples.digestPreview(), unsubscribe, true)));
        return out;
    }

    static DigestView empty(DigestView d) {
        return new DigestView(
                d.date(),
                d.dateLabel(),
                d.shortDateLabel(),
                d.preview(),
                d.subject(),
                d.preheader(),
                0,
                d.countLabel(),
                List.of(),
                List.of(),
                null,
                d.archiveUrl(),
                d.pageUrl());
    }

    @Test
    void 정기_인증_환영_메일이_R_M_FS_2_검사를_지킨다() {
        RecordingRenderer renderer = new RecordingRenderer();
        List<String> violations = new ArrayList<>();
        for (Mail mail : renderAll(renderer)) {
            if (mail.rendered().html() != null) {
                violations.addAll(html(mail.name() + " HTML", mail.rendered().html(), site.baseUrl()));
            }
            violations.addAll(text(mail.name() + " 텍스트", mail.rendered().text()));
            violations.addAll(text(mail.name() + " 제목", mail.rendered().subject()));
        }
        violations.addAll(renderer.modelViolations);
        assertThat(violations).isEmpty();
    }

    @Test
    void R_9_아카이브_링크의_문구와_주소가_맞는다() {
        List<String> violations = new ArrayList<>();
        for (Mail mail : renderAll(new RecordingRenderer())) {
            if (mail.rendered().html() != null) {
                violations.addAll(
                        archiveLinks(mail.name() + " HTML", mail.rendered().html(), site.baseUrl()));
            }
            violations.addAll(archiveText(mail.name() + " 텍스트", mail.rendered().text(), site.baseUrl()));
        }
        assertThat(violations).isEmpty();
    }

    @Test
    void R_10_src_없는_script와_on_속성이_없다() {
        List<String> violations = new ArrayList<>();
        for (Mail mail : renderAll(new RecordingRenderer())) {
            if (mail.rendered().html() != null) {
                violations.addAll(escaped(mail.name() + " HTML", mail.rendered().html()));
            }
        }
        assertThat(violations).isEmpty();
    }

    /** R-12: 모든 메일의 HTML·텍스트·제목·미리보기 문구와 모든 종류의 운영자 알림 첫 줄이 "저장소"다. */
    @Test
    void R_12_보이는_글자에_레포가_없다() {
        List<String> violations = new ArrayList<>();
        for (Mail mail : renderAll(new RecordingRenderer())) {
            RenderedMail rendered = mail.rendered();
            if (rendered.html() != null) {
                violations.addAll(wording(mail.name() + " HTML", rendered.html()));
                assertThat(Jsoup.parse(rendered.html()).body().text())
                        .as(mail.name())
                        .isNotBlank();
            }
            violations.addAll(wordingText(mail.name() + " 텍스트", rendered.text()));
            violations.addAll(wordingText(mail.name() + " 제목", rendered.subject()));
            assertThat(rendered.text()).as(mail.name()).isNotBlank();
            if (mail.name().startsWith("정기 메일")) {
                assertThat(rendered.text()).as(mail.name()).contains("저장소");
            }
            assertThat(rendered.subject()).as(mail.name()).isNotBlank();
        }
        for (String s : List.of("full", "preview", "small", "empty-handed")) {
            violations.addAll(wordingText(s + " 미리보기 문구", samples.digest(s).preheader()));
        }
        for (AlertType type : AlertType.values()) {
            violations.addAll(wordingText(
                    "운영자 알림 " + type, OperatorAlertContent.of("깃줍", type, LocalDate.of(2026, 12, 28), "내용")));
        }
        assertThat(violations).isEmpty();
    }

    /** FE-029: 그린 메일의 그림이 모두 web의 static/brand/에 있는 파일이다(06 W-5 ②). */
    @Test
    void W_5_메일_그림_파일이_static_brand에_있다() {
        List<String> violations = new ArrayList<>();
        int images = 0;
        for (Mail mail : renderAll(new RecordingRenderer())) {
            if (mail.rendered().html() != null) {
                violations.addAll(
                        brandFiles(mail.name() + " HTML", mail.rendered().html(), site.baseUrl()));
                images += Jsoup.parse(mail.rendered().html()).select("img").size();
            }
        }
        assertThat(images).isPositive();
        assertThat(violations).isEmpty();
    }

    @Test
    void 메일_템플릿을_빠짐없이_그린다() throws IOException {
        RecordingRenderer renderer = new RecordingRenderer();
        renderAll(renderer);
        Set<String> templates = new TreeSet<>();
        try (Stream<Path> files = Files.list(MAIL_TEMPLATES)) {
            files.filter(Files::isRegularFile).forEach(p -> templates.add("mail/" + p.getFileName()));
        }
        assertThat(templates).isNotEmpty();
        assertThat(renderer.templates).isEqualTo(templates);
    }

    // ── 검사 ──────────────────────────────────────────────────

    static String message(String id, String name, String what, String how) {
        return "[" + id + "] " + name + ": " + what + ". " + how + ". (design/06-code-rules.md " + id + ")";
    }

    /** 메일 그림 파일이 있는 곳: web 모듈의 정적 파일(메일은 공개 주소에서 web이 내주는 PNG를 부른다, DESIGN §8.1). */
    static final Path BRAND_STATIC = Path.of("../web/src/main/resources/static");

    /** W-5 ②: {@code <img>}가 가리키는 {@code {publicBaseUrl}/brand/} 파일이 web의 {@code static/brand/}에 있다. */
    static List<String> brandFiles(String name, String html, String publicBaseUrl) {
        List<String> out = new ArrayList<>();
        for (Element img : Jsoup.parse(html).select("img[src]")) {
            String src = img.attr("src");
            String path = src.startsWith(publicBaseUrl) ? src.substring(publicBaseUrl.length()) : src;
            if (path.startsWith("/brand/")
                    && (path.contains("..") || !Files.isRegularFile(BRAND_STATIC.resolve(path.substring(1))))) {
                out.add(MailTemplateRules.at(MailTemplateRules.W5, name + " (" + path + " 파일이 static/brand/에 없음)"));
            }
        }
        return out;
    }

    /** 메일 HTML: R-2, R-3, R-4(M-2), R-6, R-7, M-1. */
    static List<String> html(String name, String html, String publicBaseUrl) {
        Document doc = Jsoup.parse(html);
        List<String> out = new ArrayList<>();
        Element root = doc.selectFirst("html");
        if (root == null || !root.attr("lang").equals("ko")) {
            out.add(message("R-2", name, "<html lang=\"ko\">가 아닙니다", "<html lang=\"ko\">로 쓰세요"));
        }
        if (doc.title().isBlank()) {
            out.add(message("R-3", name, "<title>이 비었습니다", "메일 제목을 <title>에 넣으세요"));
        }
        for (Element img : doc.select("img")) {
            String src = img.attr("src");
            boolean ok = img.hasAttr("alt")
                    && img.hasAttr("width")
                    && img.hasAttr("height")
                    && src.startsWith(publicBaseUrl + "/brand/png/")
                    && src.endsWith(".png");
            if (!ok) {
                out.add(message(
                        "R-4",
                        name,
                        "<img src=\"" + src + "\">가 메일 그림 규칙을 어깁니다",
                        "[M-2] 메일 <img>에는" + " alt·width·height를 달고, 주소는 ${site.baseUrl}/brand/png/의 PNG만 씁니다"));
            }
        }
        for (Element e : doc.select("link[href], script[src], source[src], source[srcset], iframe[src], img[src]")) {
            String url = e.hasAttr("href") ? e.attr("href") : e.hasAttr("src") ? e.attr("src") : e.attr("srcset");
            boolean mailImage = e.tagName().equals("img") && url.startsWith(publicBaseUrl + "/brand/png/");
            if (!mailImage) {
                out.add(message(
                        "R-6",
                        name,
                        "<" + e.tagName() + ">가 " + url + "를 불러옵니다",
                        "[W-1] 메일은 공개 기준 주소의" + " /brand/png/ PNG 그림만 불러옵니다"));
            }
        }
        List<String> texts = new ArrayList<>(List.of(doc.title(), doc.body().text()));
        for (Element e : doc.getAllElements()) {
            for (Attribute a : e.attributes()) {
                if (List.of("alt", "title", "aria-label", "href").contains(a.getKey())) {
                    texts.add(a.getValue());
                }
            }
        }
        for (String t : texts) {
            out.addAll(text(name, t));
        }
        M1_FORBIDDEN
                .matcher(html)
                .results()
                .forEach(r -> out.add(message(
                        "M-1",
                        name,
                        r.group() + "가 있습니다",
                        "메일에는 SVG·웹 글꼴·<style>·<link>를 쓰지" + " 않습니다. 그림은 PNG, 스타일은 인라인입니다")));
        return out;
    }

    /** 메일 텍스트·제목: R-7. */
    static List<String> text(String name, String text) {
        List<String> out = new ArrayList<>();
        LEFTOVER.matcher(text).results().forEach(r -> {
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

    static final Pattern URL_IN_TEXT = Pattern.compile("https?://\\S+");

    /** R-9 메일 HTML: 링크 글자에 '지난 메일'·'날짜별 소개'가 있으면 /archive/dates, 아니고 '아카이브'가 있으면 /archive. */
    static List<String> archiveLinks(String name, String html, String publicBaseUrl) {
        List<String> out = new ArrayList<>();
        for (Element a : Jsoup.parse(html).select("a[href]")) {
            String label = a.text().replaceAll("\\s+", " ").trim();
            String path = archivePath(a.attr("href"), publicBaseUrl);
            String expected = archiveExpectedPath(label);
            if (expected != null && !expected.equals(path)) {
                out.add(archiveMessage(name, label, path));
            }
        }
        return out;
    }

    /** R-9 메일 텍스트: 링크 문구 줄의 주소(없으면 바로 다음 줄의 주소)가 낱말 규칙의 경로다. */
    static List<String> archiveText(String name, String text, String publicBaseUrl) {
        List<String> out = new ArrayList<>();
        List<String> lines = text.lines().toList();
        for (int i = 0; i < lines.size(); i++) {
            String line = lines.get(i);
            String expected = archiveExpectedPath(line);
            if (expected == null) {
                continue;
            }
            List<String> urls = urlsIn(line);
            if (urls.isEmpty() && i + 1 < lines.size()) {
                urls = urlsIn(lines.get(i + 1));
            }
            if (urls.isEmpty()) {
                out.add(message("R-9", name, "링크 문구 줄 '" + line.trim() + "'에 짝 주소가 없습니다", "같은 줄이나 바로 다음 줄에 주소를 두세요"));
            }
            for (String url : urls) {
                String path = archivePath(url, publicBaseUrl);
                if (!path.equals(expected)) {
                    out.add(archiveMessage(name, line.trim(), path));
                }
            }
        }
        return out;
    }

    static String archiveExpectedPath(String label) {
        if (label.contains("지난 메일") || label.contains("날짜별 소개")) {
            return "/archive/dates";
        }
        return label.contains("아카이브") ? "/archive" : null;
    }

    static List<String> urlsIn(String line) {
        return URL_IN_TEXT.matcher(line).results().map(MatchResult::group).toList();
    }

    static String archivePath(String href, String publicBaseUrl) {
        String path = href.startsWith(publicBaseUrl) ? href.substring(publicBaseUrl.length()) : href;
        return path.replaceFirst("[?#].*", "");
    }

    static String archiveMessage(String name, String label, String path) {
        return message(
                "R-9",
                name,
                "링크 '" + label + "'가 " + path + "로 갑니다",
                "'지난 메일'·'날짜별 소개'는 /archive/dates, '아카이브'는 /archive로 보내세요");
    }

    /** FS-2: 메일 모델 값은 core.view의 record·enum, String, 불리언·숫자와 그 List·Set만. */
    static List<String> modelTypes(String name, Map<String, Object> model) {
        List<String> out = new ArrayList<>();
        model.forEach((key, value) -> {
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

    /** 검사마다 일부러 어긴 예시가 그 규칙의 메시지로 실패한다 (06 §6-3). */
    @Nested
    class 어긴_예시 {

        static final String BASE = "https://gitjoop.test";

        static List<String> mail(String head, String body) {
            return html(
                    "mail/example",
                    "<html lang=\"ko\"><head>" + head + "</head><body>" + body + "</body></html>",
                    BASE);
        }

        static void failsWith(List<String> violations, String id) {
            assertThat(violations)
                    .isNotEmpty()
                    .allSatisfy(v -> assertThat(v)
                            .startsWith("[" + id + "] mail/example: ")
                            .endsWith("(design/06-code-rules.md " + id + ")"));
        }

        @Test
        void 지키는_예시는_통과한다() {
            assertThat(mail(
                            "<title>[깃줍] 제목</title>",
                            "<img src=\"" + BASE + "/brand/png/logo.png\" alt=\"깃줍\" width=\"80\" height=\"24\">"))
                    .isEmpty();
        }

        /** FE-029: 없는 자리 이름이나 지운 옛 파일을 부르면 실패하고 있는 PNG는 통과한다(06 W-5 ②). */
        @Test
        void W_5() {
            for (String file : List.of("mole-13-x-80.png", "mole-face-sleepy-240.png")) {
                assertThat(brandFiles(
                                "mail/example", "<img src=\"" + BASE + "/brand/png/" + file + "\" alt=\"x\">", BASE))
                        .singleElement()
                        .asString()
                        .startsWith(MailTemplateRules.W5)
                        .contains(file);
            }
            assertThat(brandFiles(
                            "mail/example",
                            "<img src=\"" + BASE + "/brand/png/mole-04-sleepy-160.png\" alt=\"x\">" + "<img src=\""
                                    + BASE + "/brand/png/logo-horizontal-2x.png\" alt=\"x\">",
                            BASE))
                    .isEmpty();
        }

        @Test
        void R_2() {
            failsWith(html("mail/example", "<html><head><title>t</title></head><body></body></html>", BASE), "R-2");
        }

        @Test
        void R_3() {
            failsWith(mail("<title></title>", ""), "R-3");
        }

        @ParameterizedTest
        @ValueSource(
                strings = {
                    "<img src=\"https://gitjoop.test/brand/png/logo.png\" width=\"80\" height=\"24\">",
                    "<img src=\"https://gitjoop.test/brand/png/logo.png\" alt=\"\" height=\"24\">",
                    "<img src=\"https://gitjoop.test/brand/svg/logo.png\" alt=\"\" width=\"8\" height=\"24\">",
                    "<img src=\"https://gitjoop.test/brand/png/logo.gif\" alt=\"\" width=\"8\" height=\"24\">"
                })
        void R_4_M_2(String img) {
            assertThat(mail("<title>t</title>", img))
                    .anySatisfy(v ->
                            assertThat(v).startsWith("[R-4] mail/example: ").contains("[M-2]"));
        }

        @Test
        void R_6() {
            failsWith(mail("<title>t</title>", "<iframe src=\"/a\" title=\"a\"></iframe>"), "R-6");
            assertThat(mail(
                            "<title>t</title>",
                            "<img src=\"https://cdn.example.com/a.png\" alt=\"\" width=\"1\" height=\"1\">"))
                    .anySatisfy(v -> assertThat(v).startsWith("[R-6] mail/example: "));
        }

        @ParameterizedTest
        @ValueSource(strings = {"null", "Optional[3]", "??greeting_ko??", "${digest.subject}", "[[${site.name}]]"})
        void R_7(String leftover) {
            failsWith(mail("<title>t</title>", "<p>" + leftover + "</p>"), "R-7");
            failsWith(text("mail/example", "오늘 주운 레포 " + leftover + "개"), "R-7");
        }

        @Test
        void M_1() {
            failsWith(mail("<title>t</title><style>p{}</style>", ""), "M-1");
            failsWith(mail("<title>t</title>", "<svg></svg>"), "M-1");
        }

        @Test
        void R_9() {
            failsWith(archiveLinks("mail/example", "<a href=\"" + BASE + "/archive\">지난 메일 보기</a>", BASE), "R-9");
            failsWith(archiveLinks("mail/example", "<a href=\"" + BASE + "/archive/dates\">아카이브로</a>", BASE), "R-9");
            failsWith(archiveText("mail/example", "지난 메일 모아 보기 → https://example.com/archive", BASE), "R-9");
            failsWith(
                    archiveText("mail/example", "지난 메일 모아 보기 → https://example.com/archive", "https://example.com"),
                    "R-9");
            assertThat(archiveLinks(
                            "mail/example",
                            "<a href=\"" + BASE + "/archive/dates?a=1\">지난 메일 모아 보기 →</a><a href=\"" + BASE
                                    + "/archive#x\">아카이브</a><a href=\"" + BASE + "/\">깃줍</a>",
                            BASE))
                    .isEmpty();
            assertThat(archiveText("mail/example", "지난 메일 모아 보기 → " + BASE + "/archive/dates\n수신 거부 → " + BASE, BASE))
                    .isEmpty();
            assertThat(archiveText("mail/example", "지난 메일 모아 보기 → " + BASE + "/archive", BASE))
                    .containsExactly("[R-9] mail/example: 링크 '지난 메일 모아 보기 → " + BASE + "/archive'가 /archive로 갑니다."
                            + " '지난 메일'·'날짜별 소개'는 /archive/dates, '아카이브'는 /archive로 보내세요."
                            + " (design/06-code-rules.md R-9)");
            failsWith(archiveText("mail/example", "지난 메일 모아 보기 →\nhttps://example.com/archive", BASE), "R-9");
            failsWith(
                    archiveText("mail/example", "지난 메일 모아 보기 →\nhttps://example.com/archive", "https://example.com"),
                    "R-9");
            assertThat(archiveText("mail/example", "지난 메일 모아 보기 →\n\n수신 거부 → " + BASE, BASE))
                    .containsExactly("[R-9] mail/example: 링크 문구 줄 '지난 메일 모아 보기 →'에 짝 주소가 없습니다."
                            + " 같은 줄이나 바로 다음 줄에 주소를 두세요. (design/06-code-rules.md R-9)");
            failsWith(archiveText("mail/example", "지난 메일 모아 보기 →", BASE), "R-9");
            assertThat(archiveText(
                            "mail/example", "지난 메일 모아 보기 →\nhttps://example.com/archive/dates", "https://example.com"))
                    .isEmpty();
            assertThat(archiveText("mail/example", "아카이브 → " + BASE + "/archive", BASE))
                    .isEmpty();
            failsWith(archiveText("mail/example", "아카이브 → " + BASE + "/archive/dates", BASE), "R-9");
        }

        @Test
        void R_10() {
            failsWith(
                    escaped("mail/example", "<html lang=\"ko\"><body><p><script>alert(1)</script></p></body></html>"),
                    "R-10");
            failsWith(escaped("mail/example", "<p><img src=x onerror=gitjoopR10()></p>"), "R-10");
            assertThat(escaped("mail/example", "<p><script>alert(1)</script></p>"))
                    .containsExactly("[R-10] mail/example: 바깥 글자가 이스케이프되지 않아 <script>가 생겼습니다. th:text로 내세요."
                            + " (design/06-code-rules.md R-10)");
            assertThat(escaped("mail/example", "<p>&lt;script&gt;gitjoop-r10&lt;/script&gt;</p>"))
                    .isEmpty();
        }

        @ParameterizedTest
        @ValueSource(
                strings = {
                    "<title>레포 아카이브</title>",
                    "<meta name=\"description\" content=\"오늘 주운 레포\">",
                    "<p>오늘 주운 <b>레포</b> 3개</p>",
                    "<img src=\"/a.png\" alt=\"a/b 레포 이미지\">",
                    "<input name=\"q\" placeholder=\"레포 이름으로 찾기\">",
                    "<nav aria-label=\"레포 메뉴\"></nav>",
                    "<p>모노레포를 쓰는 레포</p>"
                })
        void R_12(String html) {
            failsWith(wording("mail/example", html), "R-12");
        }

        @Test
        void R_12_모노레포와_pre_안은_통과하고_메시지는_앞뒤_글을_보인다() {
            assertThat(wording(
                            "mail/example",
                            "<title>저장소</title><p>모노레포 도구</p><img src=\"/a.png\" alt=\"모노레포\"><pre>레포: a/b</pre>"))
                    .isEmpty();
            assertThat(wordingText("mail/example", "모노레포 도구를 모은 저장소")).isEmpty();
            assertThat(wordingText("mail/example", "오늘 주운 레포 3개"))
                    .containsExactly("[R-12] mail/example: 보이는 글자에 \"레포\"가 있습니다(오늘 주운 레포 3개). \"저장소\"로 쓰세요."
                            + " (design/06-code-rules.md R-12)");
        }

        @Test
        void FS_2() {
            assertThat(modelTypes("mail/example", Map.of("digest", Optional.of("entity"))))
                    .singleElement()
                    .satisfies(v -> assertThat(v).startsWith("[FS-2] ").contains("'digest'"));
        }
    }
}
