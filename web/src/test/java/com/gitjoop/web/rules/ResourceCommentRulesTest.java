package com.gitjoop.web.rules;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Java 밖 운영 파일의 주석 검사 (FE-014, 06-code-rules.md C-1·C-2·C-3, §2.1). 모든 모듈의 {@code src/main/resources}에서
 * {@code templates/}·{@code static/}·{@code theme/}·{@code application*.yml}을 읽는다. 실제 파일은 위반이 0이고, 규칙마다 일부러 어긴
 * 예시가 그 규칙의 메시지로 실패한다(06 §6-3).
 */
class ResourceCommentRulesTest {

    static final String C1 = "[C-1] 운영 코드 주석은 한 줄만 씁니다. 설명은 지우고, 지켜야 할 동작은 테스트로, 결정의 이유는 설계 문서로 옮기세요."
            + " (design/06-code-rules.md C-1)";
    static final String C2 = "[C-2] 운영 코드 주석에 티켓·요구사항·문서 번호를 쓰지 않습니다. 번호는 커밋·PR에, 지켜야 할 동작은 테스트에 두세요."
            + " (design/06-code-rules.md C-2)";
    static final String C3 = "[C-3] TODO는 TODO(#이슈번호)로 쓰고, 주석 처리한 코드는 지우고(이력은 git에 있음), 템플릿 주석은 <!--/* */-->만 씁니다."
            + " (design/06-code-rules.md C-3)";

    static final Path ROOT = Path.of("..");
    static final List<String> MODULES = List.of("core", "mail", "batch", "web", "app");
    static final List<String> FOLDERS = List.of("templates", "static", "theme");
    static final Pattern APPLICATION = Pattern.compile("application[^/]*\\.(yml|yaml|properties)");

    static final Set<String> MARKUP = Set.of("html", "htm", "xml");
    static final Set<String> BLOCK = Set.of("css", "txt");
    static final Set<String> SCRIPT = Set.of("js");
    static final Set<String> HASH = Set.of("yml", "yaml", "properties");
    static final Set<String> NO_COMMENT = Set.of("json", "webmanifest");
    /** 그림 파일은 코드가 아니라 C 규칙이 내용을 읽지 않는다. SVG의 보안 확인은 W-1(BrandAssetsTest)이 본다(gitjoop-docs#240). */
    static final Set<String> IMAGE = Set.of("svg", "png", "jpg", "jpeg", "gif", "webp", "ico");

    static final Set<String> FONT = Set.of("woff2", "woff");

    static final Pattern NUMBER = Pattern.compile("\\b(BE|FE|TE)-\\d+|\\bF-\\d{3}|\\bDEC-\\d+|§");
    static final Pattern TODO = Pattern.compile("\\bTODO\\b(?!\\(#\\d+\\))|\\bFIXME\\b|\\bXXX\\b");
    static final Pattern MARKUP_COMMENT = Pattern.compile("<!--(.*?)-->", Pattern.DOTALL);
    static final Pattern BLOCK_COMMENT = Pattern.compile("/\\*(.*?)\\*/", Pattern.DOTALL);
    static final Pattern CODE_LINE =
            Pattern.compile("^[\\s*/]*(import |return |if \\()|[;{]\\s*$|(^[\\s*/]*|[;{}]\\s*)\\}\\s*$");

    record Comment(int line, String text, boolean multiLine, boolean parserComment) {}

    // ── 대상 파일 ─────────────────────────────────────────────

    /** 모든 모듈의 대상 파일: 저장소 루트 기준 경로. */
    static List<String> targets() {
        List<String> out = new ArrayList<>();
        for (String module : MODULES) {
            Path resources = ROOT.resolve(module).resolve("src/main/resources");
            if (!Files.isDirectory(resources)) {
                continue;
            }
            for (Path file : walk(resources)) {
                String relative = resources.relativize(file).toString().replace('\\', '/');
                String top = relative.contains("/") ? relative.substring(0, relative.indexOf('/')) : "";
                if (FOLDERS.contains(top) || APPLICATION.matcher(relative).matches()) {
                    out.add(module + "/src/main/resources/" + relative);
                }
            }
        }
        return out;
    }

    static String extension(String path) {
        String name = path.substring(path.lastIndexOf('/') + 1);
        int dot = name.lastIndexOf('.');
        return dot < 0 ? "" : name.substring(dot + 1).toLowerCase(Locale.ROOT);
    }

    private static List<Path> walk(Path root) {
        try (Stream<Path> files = Files.walk(root)) {
            return files.filter(Files::isRegularFile).sorted().toList();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static String read(String path) {
        try {
            return Files.readString(ROOT.resolve(path));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    // ── 주석 찾기 ─────────────────────────────────────────────

    static List<Comment> comments(String path, String content) {
        String ext = extension(path);
        if (MARKUP.contains(ext)) {
            return markupComments(content);
        }
        if (BLOCK.contains(ext)) {
            return blockComments(content);
        }
        if (HASH.contains(ext)) {
            return hashComments(content);
        }
        if (SCRIPT.contains(ext)) {
            return scriptComments(content);
        }
        return List.of();
    }

    /** 자바스크립트의 {@code /* *}{@code /}와 {@code //}. 줄 전체가 {@code //} 주석인 줄이 연달아 붙으면 주석 하나로 본다. */
    static List<Comment> scriptComments(String content) {
        List<Comment> out = new ArrayList<>();
        List<ScriptSource.Comment> found = ScriptSource.parse(content).comments();
        int i = 0;
        while (i < found.size()) {
            ScriptSource.Comment first = found.get(i);
            StringBuilder text = new StringBuilder(first.text());
            int end = i + 1;
            while (first.wholeLine()
                    && end < found.size()
                    && found.get(end).wholeLine()
                    && found.get(end).line() == first.line() + (end - i)) {
                text.append('\n').append(found.get(end).text());
                end++;
            }
            out.add(new Comment(first.line(), text.toString(), text.indexOf("\n") >= 0, true));
            i = end;
        }
        return out;
    }

    /** {@code <!-- -->}와, 그 밖의 {@code <style>}·{@code <script>} 안 {@code /* *}{@code /}. */
    static List<Comment> markupComments(String content) {
        List<Comment> out = new ArrayList<>();
        StringBuilder rest = new StringBuilder();
        Matcher m = MARKUP_COMMENT.matcher(content);
        int last = 0;
        while (m.find()) {
            String inner = m.group(1);
            boolean parser = inner.startsWith("/*") && !inner.startsWith("/*/") && inner.endsWith("*/");
            out.add(new Comment(lineOf(content, m.start()), inner, inner.contains("\n"), parser));
            rest.append(content, last, m.start()).append(blankLines(m.group()));
            last = m.end();
        }
        rest.append(content.substring(last));
        out.addAll(blockComments(rest.toString()));
        return out;
    }

    static List<Comment> blockComments(String content) {
        List<Comment> out = new ArrayList<>();
        Matcher m = BLOCK_COMMENT.matcher(content);
        while (m.find()) {
            out.add(new Comment(
                    lineOf(content, m.start()), m.group(1), m.group(1).contains("\n"), true));
        }
        return out;
    }

    /** YAML·properties의 {@code #}. 줄 전체가 주석인 줄이 연달아 붙으면 주석 하나로 본다. */
    static List<Comment> hashComments(String content) {
        List<Comment> out = new ArrayList<>();
        String[] lines = content.split("\n", -1);
        int i = 0;
        while (i < lines.length) {
            int at = hashAt(lines[i]);
            if (at < 0) {
                i++;
                continue;
            }
            boolean wholeLine = lines[i].substring(0, at).isBlank();
            StringBuilder text = new StringBuilder(lines[i].substring(at + 1));
            int start = i++;
            while (wholeLine && i < lines.length && lines[i].strip().startsWith("#")) {
                text.append('\n').append(lines[i].strip().substring(1));
                i++;
            }
            out.add(new Comment(start + 1, text.toString(), i - start > 1, true));
        }
        return out;
    }

    /** 따옴표 밖에서 줄 처음이나 공백 뒤에 오는 {@code #}의 위치, 없으면 -1. */
    static int hashAt(String line) {
        char quote = 0;
        for (int i = 0; i < line.length(); i++) {
            char c = line.charAt(i);
            if (quote != 0) {
                if (c == quote) {
                    quote = 0;
                }
            } else if (c == '"' || c == '\'') {
                quote = c;
            } else if (c == '#' && (i == 0 || Character.isWhitespace(line.charAt(i - 1)))) {
                return i;
            }
        }
        return -1;
    }

    private static int lineOf(String content, int index) {
        return (int) content.substring(0, index).chars().filter(c -> c == '\n').count() + 1;
    }

    private static String blankLines(String text) {
        return "\n".repeat((int) text.chars().filter(c -> c == '\n').count());
    }

    // ── 규칙 ──────────────────────────────────────────────────

    static List<String> violations(String path, String content) {
        List<String> out = new ArrayList<>();
        for (Comment c : comments(path, content)) {
            String where = " 위치: " + path + ":" + c.line() + " (" + preview(c.text()) + ")";
            if (c.multiLine()) {
                out.add(C1 + where);
            }
            if (NUMBER.matcher(c.text()).find()) {
                out.add(C2 + where);
            }
            if (!c.parserComment() || TODO.matcher(c.text()).find() || commentedCode(path, c)) {
                out.add(C3 + where);
            }
        }
        return out;
    }

    /** 자바스크립트 주석의 줄 하나라도 Java의 Checkstyle {@code C-3-code}와 같은 판별식에 걸리면 주석 처리한 코드로 본다. */
    static boolean commentedCode(String path, Comment c) {
        return SCRIPT.contains(extension(path))
                && c.text().lines().anyMatch(l -> CODE_LINE.matcher(l).find());
    }

    private static String preview(String text) {
        String one = text.strip().replaceAll("\\s+", " ");
        return one.length() > 60 ? one.substring(0, 60) + "…" : one;
    }

    // ── 테스트 ────────────────────────────────────────────────

    @Test
    void 모든_모듈의_대상_파일을_읽는다() {
        assertThat(targets())
                .contains(
                        "core/src/main/resources/theme/theme.yml",
                        "mail/src/main/resources/templates/mail/daily.html",
                        "mail/src/main/resources/templates/mail/fragments/card.txt",
                        "web/src/main/resources/templates/pages/home.html",
                        "web/src/main/resources/templates/fragments/head.html",
                        "web/src/main/resources/static/site.css",
                        "web/src/main/resources/static/admin/admin.css",
                        "app/src/main/resources/application.yml",
                        "app/src/main/resources/application-dev.yml",
                        "app/src/main/resources/application-local.yml")
                .noneMatch(p -> p.contains("/db/migration/") || p.contains("/local/"));
    }

    @Test
    void 대상_파일은_모두_주석을_읽는_형식_주석_없는_형식_그림_글꼴_중_하나다() {
        assertThat(targets()).allSatisfy(p -> assertThat(known()).as(p).contains(extension(p)));
        assertThat(targets()).contains("web/src/main/resources/static/site.webmanifest");
        assertThat(NO_COMMENT).contains(extension("web/src/main/resources/static/site.webmanifest"));
    }

    static Set<String> known() {
        Set<String> known = new HashSet<>();
        Stream.of(MARKUP, BLOCK, SCRIPT, HASH, NO_COMMENT, IMAGE, FONT).forEach(known::addAll);
        return known;
    }

    static boolean readsComments(String path) {
        String ext = extension(path);
        return MARKUP.contains(ext) || BLOCK.contains(ext) || SCRIPT.contains(ext) || HASH.contains(ext);
    }

    /** FE-029: SVG는 그림 분류라 생성기 주석이 있어도 C 규칙을 받지 않고, 분류되지 않은 확장자는 여전히 실패한다(06 C-1, gitjoop-docs#240). */
    @Test
    void 그림_파일은_IMAGE_분류이고_주석을_읽지_않는다() {
        assertThat(IMAGE).contains("svg", "png");
        assertThat(MARKUP).doesNotContain("svg");
        assertThat(FONT).contains("woff2");
        String svg = "web/src/main/resources/static/brand/svg/mole-02-excited.svg";
        assertThat(targets()).contains(svg);
        assertThat(read(svg)).contains("<!-- Generator:");
        assertThat(readsComments(svg)).isFalse();
        assertThat(readsComments("web/src/main/resources/templates/pages/home.html"))
                .isTrue();
        assertThat(known()).doesNotContain("zzz", "bin");
    }

    @Test
    void C_1_C_2_C_3_대상_파일에_위반이_없다() {
        List<String> out = new ArrayList<>();
        for (String path : targets()) {
            if (readsComments(path)) {
                out.addAll(violations(path, read(path)));
            }
        }
        assertThat(out).isEmpty();
    }

    /** 규칙마다 일부러 어긴 예시가 그 규칙의 메시지로 실패한다 (06 §6-3). */
    @Nested
    class 어긴_예시 {

        static void failsWith(List<String> violations, String message) {
            assertThat(violations).isNotEmpty().allSatisfy(v -> assertThat(v).startsWith(message + " 위치: "));
        }

        @Test
        void 여러_줄_파서_주석은_C_1() {
            failsWith(violations("web/x/pages/a.html", "<p>a</p>\n<!--/*\n  설명\n  둘째 줄\n*/-->\n"), C1);
        }

        @Test
        void 일반_HTML_주석은_C_3() {
            failsWith(violations("web/x/pages/a.html", "<p>a</p><!-- 일반 주석 -->"), C3);
            failsWith(violations("mail/x/mail/a.html", "<!--/*/ <p>프로토타입 블록</p> /*/-->"), C3);
        }

        @Test
        void CSS_번호_주석은_C_2() {
            failsWith(violations("web/x/static/a.css", "a { color: var(--accent); } /* FE-001 */"), C2);
        }

        @ParameterizedTest
        @ValueSource(strings = {"/* BE-12 */", "/* F-030 */", "/* DEC-19 */", "/* 04 §7.4 */", "/* TE-1 */"})
        void 번호_모양마다_C_2(String comment) {
            failsWith(violations("web/x/static/a.css", "a{}" + comment), C2);
            failsWith(
                    violations("web/x/pages/a.html", "<!--/*" + comment.substring(2, comment.length() - 2) + "*/-->"),
                    C2);
            failsWith(violations("app/x/application.yml", "a: 1 #" + comment.substring(2, comment.length() - 2)), C2);
        }

        @Test
        void YAML_연달은_샵_두_줄은_C_1() {
            failsWith(violations("app/x/application.yml", "# 첫째 줄\n# 둘째 줄\na: 1\n"), C1);
            failsWith(violations("core/x/theme/theme.yml", "a:\n  # 첫째 줄\n  # 둘째 줄\n  b: 1\n"), C1);
        }

        @Test
        void 여러_줄_CSS_주석과_style_안_주석은_C_1() {
            failsWith(violations("web/x/static/a.css", "/*\n * 설명\n */\na{}"), C1);
            failsWith(violations("web/x/fragments/head.html", "<style>\n/* 첫째\n   둘째 */\n</style>"), C1);
        }

        @Test
        void 번호_없는_TODO는_C_3() {
            failsWith(violations("web/x/static/a.css", "a{} /* TODO 나중에 */"), C3);
            failsWith(violations("web/x/pages/a.html", "<!--/* FIXME 고칠 것 */-->"), C3);
            failsWith(violations("app/x/application.yml", "a: 1 # XXX 확인"), C3);
        }

        @Test
        void JS_연달은_슬래시_두_줄과_여러_줄_블록_주석은_C_1() {
            failsWith(violations("web/x/static/js/a.js", "// 첫째 줄\n// 둘째 줄\ngo();\n"), C1);
            failsWith(violations("web/x/static/js/a.js", "function f() {\n  // 첫째 줄\n  // 둘째 줄\n}\n"), C1);
            failsWith(violations("web/x/static/js/a.js", "/*\n * 설명\n */\ngo();"), C1);
        }

        @Test
        void JS_번호_주석은_C_2() {
            failsWith(violations("web/x/static/js/a.js", "go(); // FE-017"), C2);
            failsWith(violations("web/x/static/js/a.js", "/* DEC-38 */ go();"), C2);
        }

        @ParameterizedTest
        @ValueSource(strings = {"// list.innerHTML = html;", "// go();", "// if (x) {", "// }", "/* return x; */"})
        void JS_주석_처리한_코드는_C_3(String comment) {
            failsWith(violations("web/x/static/js/a.js", "go();\n" + comment + "\n"), C3);
        }

        @Test
        void JS_번호_없는_TODO는_C_3() {
            failsWith(violations("web/x/static/js/a.js", "go(); // TODO 나중에"), C3);
        }

        @Test
        void JS_따옴표_안의_슬래시는_주석이_아니다() {
            assertThat(violations("web/x/static/js/a.js", "fetch('/a//b');\nconst u = \"/* x */\";\n"))
                    .isEmpty();
        }

        @Test
        void JS_정규식_글자_안의_따옴표_뒤_연달은_슬래시_두_줄도_C_1() {
            failsWith(violations("web/x/static/js/a.js", "const ok = /'/.test(s);\n// 첫째 줄\n// 둘째 줄\ngo();\n"), C1);
            failsWith(violations("web/x/static/js/a.js", "s = s.replace(/[\"`]/g, '');\n// 첫째 줄\n// 둘째 줄\n"), C1);
        }

        @Test
        void JS_CRLF_줄바꿈의_연달은_슬래시_두_줄도_C_1() {
            failsWith(violations("web/x/static/js/a.js", "// 첫째 줄\r\n// 둘째 줄\r\ngo();\r\n"), C1);
        }

        @Test
        void JS_템플릿_글자_중괄호_안의_주석도_C_3() {
            failsWith(violations("web/x/static/js/a.js", "const s = `${a /* return x; */}`;\n"), C3);
        }

        @Test
        void JS_정규식_글자_안의_슬래시는_주석이_아니다() {
            assertThat(violations("web/x/static/js/a.js", "const ok = /^https?:\\/\\//.test(u);\n"))
                    .isEmpty();
            assertThat(violations("web/x/static/js/a.js", "if (!/\\/\\/|[/*]/.test(u)) go();\n"))
                    .isEmpty();
        }

        @Test
        void JS_템플릿_글자_안_템플릿의_슬래시는_주석이_아니다() {
            assertThat(violations("web/x/static/js/a.js", "const u = `x ${y ? `https://e.com` : ''} z`;\n"))
                    .isEmpty();
            assertThat(violations("web/x/static/js/a.js", "const u = `${a}//${b}`;\nconst v = `${'/*'}`;\n"))
                    .isEmpty();
        }

        @Test
        void JS_나눗셈은_정규식이_아니다() {
            assertThat(violations("web/x/static/js/a.js", "const r = a / b / c; // 한 줄 이유\n"))
                    .isEmpty();
        }

        @Test
        void 지키는_예시는_통과한다() {
            assertThat(violations("web/x/pages/a.html", "<!--/* 한 줄 이유 */--><p>a</p>"))
                    .isEmpty();
            assertThat(violations("web/x/static/a.css", "a{} /* TODO(#12) 한 줄 */"))
                    .isEmpty();
            assertThat(violations("app/x/application.yml", "a: \"#faf8f4\"\nb: '#fff' # 한 줄\n# 따로 한 줄\n\nc: 1 # 한 줄\n"))
                    .isEmpty();
            assertThat(violations("core/x/theme/theme.yml", "bg: \"#faf8f4\"\nurl: http://a/#frag\n"))
                    .isEmpty();
            assertThat(violations("web/x/static/js/a.js", "// 한 줄 이유\ngo();\n\n// 따로 한 줄\nstop(); // 한 줄\n"))
                    .isEmpty();
        }
    }
}
