package com.gitjoop.web.fragments;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.gitjoop.web.WebSliceTest;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import javax.imageio.ImageIO;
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

    /** 두더지 자리 9개(05·06·07 자리는 없음, DESIGN.md §5.1·§5.2). */
    static final List<String> SLOTS = List.of(
            "mole-01-basic",
            "mole-02-excited",
            "mole-03-surprised",
            "mole-04-sleepy",
            "mole-08-relieved",
            "mole-09-cheering",
            "mole-10-crying",
            "mole-11-confused",
            "mole-12-empty");

    /** 웹 SVG 10개: 자리마다 하나와 가로형 로고 (FE-029, DEC-33). */
    static final List<String> SVG_FILES = Stream.concat(
                    Stream.of("logo-horizontal.svg"), SLOTS.stream().map(s -> s + ".svg"))
            .sorted()
            .toList();

    /** 메일 PNG 28개(자리마다 3크기, 로고)와 파비콘·앱 아이콘 6개(planning/brand/png/ 그대로). */
    static final List<String> PNG_FILES = Stream.concat(
                    Stream.of(
                            "app-icon-192.png",
                            "app-icon-512.png",
                            "apple-touch-icon-180.png",
                            "favicon-16.png",
                            "favicon-32.png",
                            "favicon-48.png",
                            "logo-horizontal-2x.png"),
                    SLOTS.stream().flatMap(s -> Stream.of(s + ".png", s + "-160.png", s + "-80.png")))
            .sorted()
            .toList();

    @Autowired
    MockMvc mvc;

    static Stream<String> svgUrls() {
        return SVG_FILES.stream().map(f -> "/brand/svg/" + f);
    }

    static Stream<String> pngUrls() {
        return PNG_FILES.stream().map(f -> "/brand/png/" + f);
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
    void brand_폴더에는_SVG_10개와_PNG_34개만_있다() throws IOException {
        assertThat(SVG_FILES).hasSize(10);
        assertThat(PNG_FILES).hasSize(34).noneMatch(f -> f.matches("mole-0[567].*"));
        assertThat(fileNames(BRAND)).containsExactly("png", "svg");
        assertThat(fileNames(BRAND.resolve("svg"))).containsExactlyElementsOf(SVG_FILES);
        assertThat(fileNames(BRAND.resolve("png"))).containsExactlyElementsOf(PNG_FILES);
    }

    static final Pattern ROOT_TAG = Pattern.compile("<svg\\b[^>]*>");

    static String attribute(String tag, String name) {
        Matcher m = Pattern.compile("\\s" + name + "=\"([^\"]*)\"").matcher(tag);
        assertThat(m.find()).as(tag + " " + name).isTrue();
        return m.group(1);
    }

    /** FE-029: 두더지 SVG는 맨 바깥 viewBox가 정사각형이고 width·height가 같다(DESIGN.md §5.1). */
    @ParameterizedTest(name = "{0}")
    @MethodSource("slots")
    void 두더지_SVG는_정사각형이다(String slot) throws IOException {
        String svg = Files.readString(BRAND.resolve("svg/" + slot + ".svg"));
        Matcher root = ROOT_TAG.matcher(svg);
        assertThat(root.find()).isTrue();
        String[] box = attribute(root.group(), "viewBox").trim().split("\\s+");
        assertThat(box).hasSize(4);
        assertThat(box[2]).isEqualTo(box[3]);
        assertThat(attribute(root.group(), "width")).isEqualTo(attribute(root.group(), "height"));
    }

    static Stream<String> slots() {
        return SLOTS.stream();
    }

    /** FE-029: 웹 SVG에 스크립트·바깥 그림·바깥 주소가 없다(xmlns 이름 공간 글자만 있음). */
    @ParameterizedTest(name = "{0}")
    @MethodSource("svgUrls")
    void SVG에_script_image_바깥_주소가_없다(String url) throws IOException {
        String svg = Files.readString(BRAND.resolve(url.substring("/brand/".length())));
        assertThat(svg).doesNotContainIgnoringCase("<script").doesNotContainIgnoringCase("<image");
        assertThat(svg.replace("xmlns=\"http://www.w3.org/2000/svg\"", ""))
                .doesNotContain("http:")
                .doesNotContain("https:")
                .doesNotContain("href");
    }

    /** FE-029: 두더지 PNG는 정사각형, -160은 160×160, -80은 80×80, 로고는 210×80이다(DESIGN.md §5.1). */
    @Test
    void PNG_크기() throws IOException {
        for (String slot : SLOTS) {
            BufferedImage full =
                    ImageIO.read(BRAND.resolve("png/" + slot + ".png").toFile());
            assertThat(full.getWidth()).as(slot).isEqualTo(full.getHeight()).isGreaterThanOrEqualTo(160);
            assertSize(slot + "-160.png", 160, 160);
            assertSize(slot + "-80.png", 80, 80);
        }
        assertSize("logo-horizontal-2x.png", 210, 80);
    }

    static void assertSize(String file, int width, int height) throws IOException {
        BufferedImage image = ImageIO.read(BRAND.resolve("png/" + file).toFile());
        assertThat(image.getWidth()).as(file).isEqualTo(width);
        assertThat(image.getHeight()).as(file).isEqualTo(height);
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
