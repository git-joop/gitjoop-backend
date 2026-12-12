package com.gitjoop.web.fragments;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.gitjoop.web.WebSliceTest;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;
import org.hamcrest.Matchers;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.json.JsonMapper;

/** FE-012 수용 기준: 브랜드 그림·manifest·Jua 글꼴을 앱이 정적 파일로 제공한다 (DESIGN.md §3.3·§5.1·§5.4). */
@WebSliceTest
class BrandAssetsTest {

    static final Path BRAND = WebAssets.RESOURCES.resolve("static/brand");

    /** gitjoop-docs planning/brand/svg/ 15개. */
    static final List<String> SVG_FILES = List.of(
            "app-icon-cream-square.svg",
            "app-icon-cream.svg",
            "app-icon-dark.svg",
            "app-icon-sky.svg",
            "logo-horizontal-on-dark.svg",
            "logo-horizontal.svg",
            "logo-vertical.svg",
            "mole-face-basic.svg",
            "mole-face-happy.svg",
            "mole-face-sleepy.svg",
            "mole-face-surprised.svg",
            "mole-symbol-simple.svg",
            "mole-symbol-tiny.svg",
            "mole-symbol.svg",
            "wordmark.svg");

    /** gitjoop-docs planning/brand/png/ 13개. */
    static final List<String> PNG_FILES = List.of(
            "app-icon-192.png",
            "app-icon-512.png",
            "apple-touch-icon-180.png",
            "favicon-16.png",
            "favicon-32.png",
            "favicon-48.png",
            "github-avatar-500.png",
            "logo-horizontal-2x.png",
            "mole-face-basic-240.png",
            "mole-face-happy-240.png",
            "mole-face-sleepy-240.png",
            "mole-face-surprised-240.png",
            "mole-symbol-512.png");

    @Autowired
    MockMvc mvc;

    static Stream<String> svgUrls() {
        return Stream.of(
                "/brand/svg/logo-horizontal.svg",
                "/brand/svg/logo-horizontal-on-dark.svg",
                "/brand/svg/mole-symbol.svg",
                "/brand/svg/mole-face-basic.svg",
                "/brand/svg/mole-face-happy.svg",
                "/brand/svg/mole-face-surprised.svg",
                "/brand/svg/mole-face-sleepy.svg");
    }

    static Stream<String> pngUrls() {
        return Stream.of(
                "/brand/png/logo-horizontal-2x.png",
                "/brand/png/mole-face-basic-240.png",
                "/brand/png/mole-face-happy-240.png",
                "/brand/png/mole-face-surprised-240.png",
                "/brand/png/mole-face-sleepy-240.png",
                "/brand/png/favicon-16.png",
                "/brand/png/favicon-32.png",
                "/brand/png/favicon-48.png",
                "/brand/png/apple-touch-icon-180.png",
                "/brand/png/app-icon-192.png",
                "/brand/png/app-icon-512.png");
    }

    static List<String> fileNames(Path folder) throws IOException {
        try (Stream<Path> files = Files.list(folder)) {
            return files.map(p -> p.getFileName().toString()).sorted().toList();
        }
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("svgUrls")
    void 웹용_SVG가_image_svg_xml로_나온다(String url) throws Exception {
        mvc.perform(get(url)).andExpect(status().isOk()).andExpect(content().contentType("image/svg+xml"));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("pngUrls")
    void 메일과_파비콘용_PNG가_image_png로_나온다(String url) throws Exception {
        mvc.perform(get(url)).andExpect(status().isOk()).andExpect(content().contentType("image/png"));
    }

    @Test
    void brand_폴더에는_SVG_15개와_PNG_13개만_있다() throws IOException {
        assertThat(fileNames(BRAND)).containsExactly("png", "svg");
        assertThat(fileNames(BRAND.resolve("svg"))).containsExactlyElementsOf(SVG_FILES);
        assertThat(fileNames(BRAND.resolve("png"))).containsExactlyElementsOf(PNG_FILES);
    }

    @Test
    void manifest가_application_manifest_json으로_나온다() throws Exception {
        mvc.perform(get("/site.webmanifest"))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith("application/manifest+json"));
    }

    @Test
    void manifest가_192와_512_PNG_아이콘_두_개를_가리킨다() throws Exception {
        byte[] body = mvc.perform(get("/site.webmanifest"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.icons.length()").value(2))
                .andExpect(jsonPath("$.icons[0].src").value("/brand/png/app-icon-192.png"))
                .andExpect(jsonPath("$.icons[0].sizes").value("192x192"))
                .andExpect(jsonPath("$.icons[1].src").value("/brand/png/app-icon-512.png"))
                .andExpect(jsonPath("$.icons[1].sizes").value("512x512"))
                .andExpect(jsonPath("$.theme_color").doesNotExist())
                .andExpect(jsonPath("$.background_color").doesNotExist())
                .andExpect(jsonPath("$.icons[*].src", Matchers.everyItem(Matchers.startsWith("/brand/png/"))))
                .andReturn()
                .getResponse()
                .getContentAsByteArray();
        assertThat(JsonMapper.builder().build().readTree(body).isObject()).isTrue();
        assertThat(new String(body, StandardCharsets.UTF_8))
                .contains("\"name\": \"깃줍\"")
                .contains("\"short_name\": \"깃줍\"");
    }

    @Test
    void Jua_글꼴이_woff2로_나온다() throws Exception {
        byte[] body = mvc.perform(get("/fonts/display-regular.woff2"))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsByteArray();
        assertThat(new String(body, 0, 4, StandardCharsets.US_ASCII)).isEqualTo("wOF2");
    }

    @Test
    void Jua_라이선스_전문이_함께_나온다() throws Exception {
        byte[] body = mvc.perform(get("/fonts/OFL-Jua.txt"))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsByteArray();
        String text = new String(body, StandardCharsets.UTF_8);
        assertThat(text.lines().findFirst()).hasValue("Copyright 2018 The Jua Project Authors");
        assertThat(text).contains("SIL OPEN FONT LICENSE Version 1.1");
    }
}
