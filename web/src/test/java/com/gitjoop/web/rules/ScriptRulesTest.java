package com.gitjoop.web.rules;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * 자바스크립트 파일 검사 (FE-016, 06-code-rules.md FS-8, 03-frontend-stack.md §2). {@code static/} 아래 모든 {@code .js}에서 주석을
 * 뺀 글자를 본다. 실제 파일은 위반이 0이고, 금지 글자마다 일부러 어긴 예시가 FS-8 메시지로 실패한다(06 §6-3).
 */
class ScriptRulesTest {

    static final String FS8_ADVICE = ". HTML은 서버가 그린 것을 노드로 옮기고(DOMParser·replaceChildren), 글자는 textContent로 넣으세요."
            + " 바깥 주소·방문자 저장소는 쓰지 않습니다. (design/06-code-rules.md FS-8)";

    static final List<Pattern> FORBIDDEN = List.of(
            Pattern.compile("\\binnerHTML\\b"),
            Pattern.compile("\\bouterHTML\\b"),
            Pattern.compile("\\binsertAdjacentHTML\\b"),
            Pattern.compile("\\bdocument\\s*\\.\\s*write"),
            Pattern.compile("\\bcreateContextualFragment\\b"),
            Pattern.compile("\\beval\\s*\\("),
            Pattern.compile("\\bnew\\s+Function\\b"),
            Pattern.compile("\\b(?:setTimeout|setInterval)\\s*\\(\\s*['\"`]"),
            Pattern.compile("\\blocalStorage\\b"),
            Pattern.compile("\\bsessionStorage\\b"),
            Pattern.compile("\\bindexedDB\\b"),
            Pattern.compile("\\bdocument\\s*\\.\\s*cookie\\b"));
    static final Pattern EXTERNAL_STRING = Pattern.compile("^.\\s*(?:https?:|//)", Pattern.CASE_INSENSITIVE);

    static String fs8(String file, String found) {
        return "[FS-8] " + file + ": " + found + FS8_ADVICE;
    }

    /** {@code static/} 아래 모든 {@code .js}의 상대 경로. */
    static List<String> scripts() {
        try (Stream<Path> files = Files.walk(TemplateRules.STATIC)) {
            return files.filter(Files::isRegularFile)
                    .filter(p -> p.toString().endsWith(".js"))
                    .map(p -> TemplateRules.STATIC.relativize(p).toString().replace('\\', '/'))
                    .sorted()
                    .toList();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    static List<String> violations(String file, String js) {
        List<String> out = new ArrayList<>();
        ScriptSource source = ScriptSource.parse(js);
        for (Pattern p : FORBIDDEN) {
            Matcher m = p.matcher(source.code());
            while (m.find()) {
                out.add(fs8(file, m.group()));
            }
        }
        for (String literal : source.strings()) {
            if (EXTERNAL_STRING.matcher(literal).find()) {
                out.add(fs8(file, literal));
            }
        }
        return out;
    }

    @ParameterizedTest
    @ValueSource(strings = {"th:src=\"\"", "th:src=\"@{}\""})
    void FS_7_th_src가_빈_script는_앞쪽_메시지로_실패한다(String src) {
        assertThat(ScriptTable.violations(
                        "pages/repo-archive.html", "<body><script " + src + " defer></script></body>"))
                .containsExactly(TemplateRules.FS7 + " 위치: pages/repo-archive.html (<script>의 th:src가 빔)")
                .allSatisfy(m -> assertThat(m).doesNotContain(": 은"));
    }

    @Test
    void FS_7_static_아래_js_파일_목록은_스크립트_파일_표와_같다() {
        assertThat(scripts())
                .containsExactlyInAnyOrderElementsOf(
                        ScriptTable.FILES.keySet().stream().map(f -> "js/" + f).toList());
    }

    @Test
    void FS_7_주소가_없는_script는_표_밖_메시지를_내지_않고_표에_없는_파일은_그_주소로_낸다() {
        assertThat(ScriptTable.violations("pages/x.html", "<body><script>alert(1)</script></body>"))
                .isNotEmpty()
                .allSatisfy(m -> assertThat(m).startsWith(TemplateRules.FS7).doesNotContain(": 은"));
        assertThat(ScriptTable.violations(
                        "pages/repo-archive.html", "<body><script th:src=\"@{/js/other.js}\" defer></script></body>"))
                .anySatisfy(m ->
                        assertThat(m).startsWith("[FS-7] pages/repo-archive.html: /js/other.js은 스크립트 파일 표에 없습니다."));
    }

    @Test
    void FS_8_static의_자바스크립트_파일에_금지_글자가_없다() {
        List<String> out = new ArrayList<>();
        for (String path : scripts()) {
            try {
                out.addAll(violations("static/" + path, Files.readString(TemplateRules.STATIC.resolve(path))));
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        }
        assertThat(out).isEmpty();
    }

    /** FE-062: 정렬 선택지는 서버가 정하므로 {@code archive.js}에는 정렬 값과 이름이 없다. */
    @Test
    void archive_js에_정렬_값과_이름이_없다() throws IOException {
        String js = Files.readString(TemplateRules.STATIC.resolve("js/archive.js"));

        assertThat(sortNames(js)).isEmpty();
        assertThat(sortNames("if (sort === 'relevance' || sort === \"name\") { label = '관련도순'; }"))
                .containsExactly("'relevance'", "\"name\"", "'관련도순'");
    }

    /** FE-064: {@code find}는 따로 보내는 요청 한 곳에만 있고 그 요청은 303을 따라가지 않는다. */
    @Test
    void archive_js는_find를_따라가지_않는_요청_한_곳에서만_보낸다() throws IOException {
        String code = ScriptSource.parse(Files.readString(TemplateRules.STATIC.resolve("js/archive.js")))
                .code();

        assertThat(code).containsOnlyOnce("find").containsOnlyOnce("redirect: 'manual'");
        assertThat(code.substring(code.indexOf("function report()"), code.indexOf("function ask()")))
                .contains("find: '1'", "redirect: 'manual'");
    }

    static List<String> sortNames(String js) {
        Pattern names = Pattern.compile(".(?:relevance|recent|stars|name|관련도순|최근 소개순|별 많은 순|이름순).");
        return ScriptSource.parse(js).strings().stream()
                .filter(names.asMatchPredicate())
                .toList();
    }

    /** 금지 글자마다 일부러 어긴 예시가 FS-8 메시지로 실패한다 (06 §6-3). */
    @Nested
    class 어긴_예시 {

        @ParameterizedTest
        @CsvSource(delimiter = '|', quoteCharacter = '^', textBlock = """
                list.innerHTML = html;                          | innerHTML
                item.outerHTML = html;                          | outerHTML
                list.insertAdjacentHTML('beforeend', html);     | insertAdjacentHTML
                document.write(html);                           | document.write
                range.createContextualFragment(html);           | createContextualFragment
                eval(text);                                     | eval(
                const f = new Function('a', 'return a');        | new Function
                setTimeout('go()', 100);                        | setTimeout('
                setInterval("go()", 100);                       | setInterval("
                localStorage.setItem('q', q);                   | localStorage
                sessionStorage.getItem('q');                    | sessionStorage
                indexedDB.open('gitjoop');                      | indexedDB
                document.cookie = 'a=1';                        | document.cookie
                fetch('https://api.example.com/x');             | 'https://api.example.com/x'
                fetch("http://example.com");                    | "http://example.com"
                img.src = `//cdn.example.com/a.png`;            | `//cdn.example.com/a.png`
                """)
        void 금지_글자마다_FS_8(String js, String found) {
            assertThat(violations("static/js/x.js", js)).contains(fs8("static/js/x.js", found));
        }

        @Test
        void 대괄호로_부른_innerHTML도_FS_8() {
            assertThat(violations("static/js/x.js", "el['innerHTML'] = html;"))
                    .contains(fs8("static/js/x.js", "innerHTML"));
        }

        @Test
        void 템플릿_글자_안_템플릿의_바깥_주소도_FS_8() {
            assertThat(violations("static/js/x.js", "const u = `x ${y ? `https://e.com` : ''} z`;"))
                    .contains(fs8("static/js/x.js", "`https://e.com`"));
        }

        @Test
        void 템플릿_글자의_중괄호_안_문자열의_바깥_주소도_FS_8() {
            assertThat(violations("static/js/x.js", "const u = `${'https://e.com'}`;"))
                    .contains(fs8("static/js/x.js", "'https://e.com'"));
            assertThat(violations("static/js/x.js", "const u = `a ${f({k: \"//cdn.e.com\"})} b`;"))
                    .contains(fs8("static/js/x.js", "\"//cdn.e.com\""));
        }

        @Test
        void 정규식_글자_뒤_같은_줄의_금지_글자도_FS_8() {
            assertThat(violations("static/js/x.js", "if (/^https?:\\/\\//.test(u)) el.innerHTML = u;"))
                    .contains(fs8("static/js/x.js", "innerHTML"));
            assertThat(violations("static/js/x.js", "const ok = /[/'\"]/.test(s); localStorage.clear();"))
                    .contains(fs8("static/js/x.js", "localStorage"));
        }

        @Test
        void 템플릿_글자의_중괄호_뒤_코드의_금지_글자도_FS_8() {
            assertThat(violations("static/js/x.js", "const s = `${a}`; eval(s);"))
                    .contains(fs8("static/js/x.js", "eval("));
        }
    }

    /** 문자열·정규식·템플릿 글자의 경계를 바르게 읽어 정상 코드를 막지 않는다. */
    @Nested
    class 지키는_예시 {

        @Test
        void 정규식_글자_안의_슬래시와_따옴표는_문자열이나_주석이_아니다() {
            assertThat(violations("static/js/x.js", "const ok = /^https?:\\/\\//.test(u);"))
                    .isEmpty();
            assertThat(violations("static/js/x.js", "s.replace(/[\"]/g, '');\n// innerHTML 대신 replaceChildren\n"))
                    .isEmpty();
            assertThat(violations("static/js/x.js", "return /'/.test(s);\n// innerHTML 대신 textContent\n"))
                    .isEmpty();
        }

        @Test
        void 나눗셈은_정규식이_아니다() {
            assertThat(violations("static/js/x.js", "const r = a / b / c; // innerHTML 아님\n"))
                    .isEmpty();
            assertThat(violations("static/js/x.js", "const r = (a + 1) / 2 / f(x)[0]; // 이유\n"))
                    .isEmpty();
        }

        @Test
        void 템플릿_글자의_중괄호_안_같은_앱_주소는_통과한다() {
            assertThat(violations("static/js/x.js", "fetch(`/archive?${new URLSearchParams({q: '/a'})}`);"))
                    .isEmpty();
        }

        @Test
        void 지키는_예시는_통과한다() {
            String js = """
                    const form = document.querySelector('.archive-search');
                    let timer;
                    form.addEventListener('input', () => {
                      clearTimeout(timer);
                      timer = setTimeout(async () => {
                        const q = form.q.value.replace(/\\s+/g, ' ').trim();
                        const url = `/archive?${new URLSearchParams({q, page: '1'})}`;
                        if (!/^\\/(?!\\/)/.test(url)) return;
                        const res = await fetch(url);
                        const doc = new DOMParser().parseFromString(await res.text(), 'text/html');
                        list.replaceChildren(...doc.querySelector('.archive-list').childNodes);
                        count.textContent = doc.querySelector('.archive-count').textContent;
                      }, 200);
                    });
                    """;
            assertThat(violations("static/js/archive.js", js)).isEmpty();
        }

        @Test
        void 주석_안의_글자는_보지_않는다() {
            assertThat(violations("static/js/x.js", "// innerHTML 대신 replaceChildren\nlist.replaceChildren();"))
                    .isEmpty();
            assertThat(violations("static/js/x.js", "/* eval( localStorage */ go();"))
                    .isEmpty();
        }
    }
}
