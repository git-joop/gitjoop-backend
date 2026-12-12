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
        void 지키는_예시는_통과한다() {
            String js = """
                    const form = document.querySelector('.archive-search');
                    let timer;
                    form.addEventListener('input', () => {
                      clearTimeout(timer);
                      timer = setTimeout(async () => {
                        const res = await fetch('/archive?' + new URLSearchParams(new FormData(form)));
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
