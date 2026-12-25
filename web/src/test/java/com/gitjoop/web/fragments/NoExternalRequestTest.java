package com.gitjoop.web.fragments;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.gitjoop.web.WebSliceTest;
import com.gitjoop.web.rules.RenderedCss;
import com.gitjoop.web.rules.ScriptTable;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.List;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MockMvc;

/** FE-001 수용 기준: 외부 CDN 요청이 없다(글꼴 포함). 글꼴·CSS는 앱이 직접 제공한다. */
@WebSliceTest
class NoExternalRequestTest {

    /** 브라우저가 자동으로 불러오는 외부 주소: url(http..), @import, src/href="http..", //cdn 형태. */
    static final Pattern EXTERNAL_LOAD = Pattern.compile(
            "url\\(\\s*['\"]?(https?:)?//|@import|<(link|script|img|iframe|source)[^>]*\\s(src|href)=\"(https?:)?//",
            Pattern.CASE_INSENSITIVE);

    @Autowired
    MockMvc mvc;

    static Stream<Path> templates() {
        return WebAssets.templates().stream();
    }

    @Test
    void site_css가_외부_주소를_불러오지_않는다() throws Exception {
        assertThat(EXTERNAL_LOAD
                        .matcher(RenderedCss.withoutComments(RenderedCss.publicPage(mvc)))
                        .find())
                .isFalse();
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("templates")
    void 템플릿이_외부_주소를_불러오지_않는다(Path template) {
        String html = WebAssets.templateWithoutComments(template);
        assertThat(EXTERNAL_LOAD.matcher(html).find()).isFalse();
        String path = WebAssets.TEMPLATES.relativize(template).toString().replace('\\', '/');
        assertThat(ScriptTable.violations(path, WebAssets.read(template))).isEmpty();
    }

    @ParameterizedTest(name = "{0}: {1}")
    @CsvSource(
            delimiter = '|',
            value = {
                "pages/repo-archive.html | <script>alert(1)</script>",
                "pages/repo-archive.html | <script src=\"https://cdn.example.com/x.js\" defer></script>",
                "pages/repo-archive.html | <script th:src=\"@{/js/archive.js}\"></script>",
                "pages/home.html | <script th:src=\"@{/js/archive.js}\" defer></script>",
                "pages/archive-detail.html | <script th:src=\"@{/js/archive.js}\" defer></script>",
                "pages/archive-detail.html | <script th:src=\"@{/js/detail.js}\" defer></script>",
                "pages/repo-archive.html | <script th:src=\"@{/js/detail.js}\" defer></script>",
                "pages/repo-archive.html | <script th:src=\"@{/js/other.js}\" defer></script>"
            })
    void 스크립트_파일_표_밖의_script는_FS_7로_실패한다(String path, String script) {
        assertThat(ScriptTable.violations(path, "<body>" + script + "</body>"))
                .isNotEmpty()
                .allSatisfy(m -> assertThat(m).startsWith("[FS-7] "));
    }

    @ParameterizedTest(name = "{0}: {1}")
    @CsvSource({"pages/repo-archive.html, archive.js", "pages/repo.html, detail.js"})
    void 표의_짝은_통과한다(String path, String file) {
        assertThat(ScriptTable.violations(path, "<body><script th:src=\"@{/js/" + file + "}\" defer></script></body>"))
                .isEmpty();
    }

    @Test
    void 렌더링된_페이지가_불러오는_자원은_모두_앱_안의_주소다() throws Exception {
        String html = mvc.perform(get(FragmentProbeController.PATH))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();
        List<String> loaded = Pattern.compile("<(link|script|img|iframe|source)\\b[^>]*\\s(href|src)=\"([^\"]*)\"")
                .matcher(html)
                .results()
                .map(r -> r.group(3))
                .toList();
        assertThat(loaded).isNotEmpty().allSatisfy(u -> assertThat(u).matches("/[^/].*"));
        assertThat(loaded).contains("/brand/svg/logo-horizontal.svg");
        assertThat(html).doesNotContain("<script");
        String style = html.substring(html.indexOf("<style>"), html.indexOf("</style>"));
        assertThat(EXTERNAL_LOAD.matcher(style).find()).isFalse();
        assertThat(style).contains("url(\"/fonts/web-regular.woff2\")");
    }

    @Test
    void 글꼴과_CSS를_앱이_직접_제공한다() throws Exception {
        mvc.perform(get("/site.css"))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith("text/css"));
        for (String font : List.of(
                "/fonts/web-regular.woff2",
                "/fonts/web-bold.woff2",
                "/fonts/display-regular.woff2",
                "/fonts/mono-regular.woff2",
                "/fonts/mono-bold.woff2")) {
            byte[] body = mvc.perform(get(font))
                    .andExpect(status().isOk())
                    .andReturn()
                    .getResponse()
                    .getContentAsByteArray();
            assertThat(new String(body, 0, 4, StandardCharsets.UTF_8))
                    .as(font + "는 WOFF2 파일")
                    .isEqualTo("wOF2");
        }
        for (String license : List.of("/fonts/OFL-Pretendard.txt", "/fonts/OFL-JetBrainsMono.txt")) {
            String body = mvc.perform(get(license))
                    .andExpect(status().isOk())
                    .andReturn()
                    .getResponse()
                    .getContentAsString();
            assertThat(body).as(license).contains("SIL Open Font License, Version 1.1");
        }
        assertThat(body("/fonts/OFL-Pretendard.txt")).contains("Reserved Font Name Pretendard");
        assertThat(body("/fonts/OFL-JetBrainsMono.txt")).contains("The JetBrains Mono Project Authors");
        mvc.perform(get("/fonts/OFL.txt")).andExpect(status().isNotFound());
    }

    String body(String path) throws Exception {
        return mvc.perform(get(path)).andReturn().getResponse().getContentAsString();
    }
}
