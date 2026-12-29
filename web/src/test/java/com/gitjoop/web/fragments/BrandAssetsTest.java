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
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import javax.imageio.ImageIO;
import org.hamcrest.Matchers;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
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

    /**
     * 땅굴 장면·땅 띠 SVG 8개(FE-037, 커밋 {@code 3baeed2})와 언덕 8개·편지·별 3개(FE-042), gitjoop-docs {@code planning/brand/scene/}
     * 원본의 SHA-256 (DEC-44).
     */
    static final Map<String, String> SCENES = Map.ofEntries(
            Map.entry("scene-burrow-desktop.svg", "fff1681f16a15f91a22e1202a458169240a449e13e5877dddd08e8282dafb580"),
            Map.entry(
                    "scene-burrow-desktop-dark.svg",
                    "a07db0f27e0df3cd853ee3e292f0014b8e72913eb8893e143797a34a31fbeeb9"),
            Map.entry("scene-burrow-mobile.svg", "e14ffd7d0ee36bc8e0e29177be14983bb21b5835f9d2bad745a44419a6866560"),
            Map.entry(
                    "scene-burrow-mobile-dark.svg", "6ad86df6b56da43199c7629a57ff891cd0f5084ebe256f6ddbeba99a79a3eb81"),
            Map.entry("scene-strip-desktop.svg", "5587bae48288595f65bece64fb48559f675e3f81ffb9a594d7dfd354d081cb94"),
            Map.entry(
                    "scene-strip-desktop-dark.svg", "efa20a554dc1629fc8e9c415c8372d7d624fe5b790ed7b224a6b1e2f717fae04"),
            Map.entry("scene-strip-mobile.svg", "eb27be6263445c18940441e8d1680a296fe93de7ec09a24dd957489a6354b134"),
            Map.entry(
                    "scene-strip-mobile-dark.svg", "cd3bca9985c377988414fde91646533c6befbcb42b665de8e942045307caf61c"),
            Map.entry(
                    "scene-hill-desktop-dark.svg", "7136845321c2ba478bad494e776d8e52c4c1fc2db607cb9379bee253aac830fb"),
            Map.entry(
                    "scene-hill-desktop-empty-dark.svg",
                    "b1c52014fa6ec302735218e86106ceb7d235b811088bd50d38eedba05f38a471"),
            Map.entry(
                    "scene-hill-desktop-empty.svg", "b603409c2509e91851f4917253a899a6527e75c05196be2643cc7d39ce2028c6"),
            Map.entry("scene-hill-desktop.svg", "1621e0b4b0b98769cd4b6c2bf04e7fc0984469ef2ef4bc496d256f003023a520"),
            Map.entry("scene-hill-mobile-dark.svg", "142ff5aff02858bc1551e6b53058199b2bc42ddd5f0a647b2e66844d1073f502"),
            Map.entry(
                    "scene-hill-mobile-empty-dark.svg",
                    "c1148e26b4f704cd3998e95c17f0b01d0cce074cc81bcc787967f7c8fab23241"),
            Map.entry(
                    "scene-hill-mobile-empty.svg", "785fa3a08ce9b251fd88e34d84d6ff9f6226cf3c2a4e90b93a6519010499c64b"),
            Map.entry("scene-hill-mobile.svg", "7afaf7de4b35f1a3df69502c95bb08a1aab4808830db7e14ad07ce1556c0ae90"),
            Map.entry("scene-letter.svg", "85b6440b5e9669a589806f80fec866c634222d28954d2727f39c2deea0110c65"),
            Map.entry("scene-letter-star.svg", "33de35a9bccb365f5dfadf50e3db7288bf298918b54fb09a9024cdaa29679cc8"),
            Map.entry("scene-star.svg", "43d0f58d223ca51bcbed6b1c848077606542c66a8275072c9f52a4211cf10aa7"));

    /** 메일 머리 땅굴 그림 (FE-037, DESIGN.md §8.1). */
    static final List<String> MAIL_SCENES =
            List.of("scene-mail-basic.png", "scene-mail-cheering.png", "scene-mail-sleepy.png");

    /** 정기·환영 메일의 빈손 그림: 위쪽 투명한 부분을 잘라 낸 파일 (FE-043, DESIGN.md §5.1). */
    static final String EMPTY_WIDE = "mole-12-empty-wide.png";

    /** 웹 SVG 30개: 자리마다 하나, 가로형 로고와 어두운 화면 로고, 장면·땅 띠 8개, 언덕과 굴 안 그림 11개 (FE-029, DEC-33, FE-037, FE-042). */
    static final List<String> SVG_FILES = Stream.of(
                    Stream.of("logo-horizontal.svg", "logo-horizontal-dark.svg"),
                    SLOTS.stream().map(s -> s + ".svg"),
                    SCENES.keySet().stream())
            .flatMap(Function.identity())
            .sorted()
            .toList();

    /** 링크 미리 보기 그림 (FE-068, DESIGN.md §5.6)과 gitjoop-docs {@code planning/brand/png/share-card.png} 원본의 SHA-256. */
    static final String SHARE_CARD = "share-card.png";

    static final String SHARE_CARD_SHA_256 = "b18526e739d228d6a52c1cece5843ffcb288d8b87ff91c9f623dabc2fba5bc70";

    /** 메일 PNG 32개(자리마다 3크기, 빈손 가로 그림, 로고, 땅굴 그림 3개)와 파비콘·앱 아이콘 6개(planning/brand/png/ 그대로), 링크 미리 보기 그림 1개. */
    static final List<String> PNG_FILES = Stream.of(
                    Stream.of(
                            "app-icon-192.png",
                            "app-icon-512.png",
                            "apple-touch-icon-180.png",
                            "favicon-16.png",
                            "favicon-32.png",
                            "favicon-48.png",
                            "logo-horizontal-2x.png",
                            EMPTY_WIDE,
                            SHARE_CARD),
                    SLOTS.stream().flatMap(s -> Stream.of(s + ".png", s + "-160.png", s + "-80.png")),
                    MAIL_SCENES.stream())
            .flatMap(Function.identity())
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
    void brand_폴더에는_SVG_30개와_PNG_39개만_있다() throws IOException {
        assertThat(SVG_FILES).hasSize(30);
        assertThat(PNG_FILES).hasSize(39).noneMatch(f -> f.matches("mole-0[567].*"));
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

    static final Path STATIC = WebAssets.RESOURCES.resolve("static");
    static final String W1 = "[W-1] 바깥 주소에서 script·CSS·글꼴·그림을 불러오지 않습니다. 파일을 web의 static/에 두고 @{/…}로 부르세요."
            + " (design/06-code-rules.md W-1)";
    static final Pattern SVG_FORBIDDEN = Pattern.compile(
            "<script|<image|<foreignObject|\\son[a-zA-Z]+\\s*=|href|https?:|//", Pattern.CASE_INSENSITIVE);

    /** 06 W-1 웹 SVG 파일: 스크립트·바깥 그림·이벤트 속성·링크·바깥 주소(맨 바깥 xmlns 이름 공간 글자 빼고). */
    static List<String> svgViolations(String file, String svg) {
        String body = svg.replaceFirst("xmlns=\"http://www\\.w3\\.org/2000/svg\"", "");
        return SVG_FORBIDDEN
                .matcher(body)
                .results()
                .map(r -> W1 + " 위치: " + file + "(" + r.group().trim() + ")")
                .toList();
    }

    static List<Path> staticSvgs() throws IOException {
        try (Stream<Path> files = Files.walk(STATIC)) {
            return files.filter(p -> p.toString().endsWith(".svg")).sorted().toList();
        }
    }

    /** FE-029: static/ 아래 모든 SVG에 스크립트·바깥 그림·바깥 주소가 없다(06 W-1, gitjoop-docs#240). */
    @Test
    void W_1_static의_모든_SVG에_script_image_바깥_주소가_없다() throws IOException {
        List<Path> svgs = staticSvgs();
        assertThat(svgs).hasSizeGreaterThanOrEqualTo(SVG_FILES.size());
        List<String> out = new ArrayList<>();
        for (Path svg : svgs) {
            out.addAll(svgViolations(STATIC.relativize(svg).toString(), Files.readString(svg)));
        }
        assertThat(out).isEmpty();
    }

    /** FE-061 (DEC-60): 분류 아이콘은 조각의 인라인 SVG라 static/에는 브랜드 SVG만 있다. */
    @Test
    void static의_SVG_파일은_브랜드_폴더에만_있다() throws IOException {
        assertThat(staticSvgs()).allMatch(svg -> svg.startsWith(BRAND.resolve("svg")));
    }

    /** 일부러 어긴 SVG는 [W-1]로 실패하고, 생성기 주석만 있는 SVG는 통과한다(06 §6-3). */
    @ParameterizedTest(name = "{0}")
    @ValueSource(
            strings = {
                "<svg xmlns=\"http://www.w3.org/2000/svg\"><script/></svg>",
                "<svg xmlns=\"http://www.w3.org/2000/svg\" onload=\"x()\"></svg>",
                "<svg xmlns=\"http://www.w3.org/2000/svg\"><image href=\"a.png\"/></svg>",
                "<svg xmlns=\"http://www.w3.org/2000/svg\"><foreignObject></foreignObject></svg>",
                "<svg xmlns=\"http://www.w3.org/2000/svg\"><use xlink:href=\"#a\"/></svg>",
                "<svg xmlns=\"http://www.w3.org/2000/svg\"><path d=\"M0 0\" fill=\"url(https://x/a)\"/></svg>",
                "<svg xmlns=\"http://www.w3.org/2000/svg\"><style>rect{fill:url(//x/a)}</style></svg>",
                "<svg xmlns=\"http://www.w3.org/2000/svg\"><style>@import url(//x);</style></svg>"
            })
    void W_1_어긴_SVG(String svg) {
        assertThat(svgViolations("x.svg", svg))
                .isNotEmpty()
                .allSatisfy(v -> assertThat(v).startsWith(W1));
    }

    /** 프로토콜 없는 바깥 주소(//)는 파일 이름과 찾은 글자 // 를 적고 실패한다(06 W-1, FE-032). */
    @ParameterizedTest(name = "{0}")
    @ValueSource(
            strings = {
                "<svg xmlns=\"http://www.w3.org/2000/svg\"><style>rect{fill:url(//x/a)}</style></svg>",
                "<svg xmlns=\"http://www.w3.org/2000/svg\"><style>@import url(//x);</style></svg>"
            })
    void W_1_SVG의_프로토콜_없는_바깥_주소는_파일과_글자를_적고_실패한다(String svg) {
        assertThat(svgViolations("brand/svg/x.svg", svg)).containsExactly(W1 + " 위치: brand/svg/x.svg(//)");
    }

    @Test
    void W_1_맨_바깥_xmlns만_있는_SVG는_통과한다() {
        assertThat(svgViolations("x.svg", "<svg xmlns=\"http://www.w3.org/2000/svg\"><rect/></svg>"))
                .isEmpty();
    }

    @Test
    void W_1_생성기_주석만_있는_SVG는_통과한다() {
        assertThat(svgViolations(
                        "x.svg",
                        "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n<!-- Generator: x -->\n"
                                + "<svg version=\"1.1\" xmlns=\"http://www.w3.org/2000/svg\" viewBox=\"0 0 1 1\">"
                                + "<path d=\"M0 0\" fill=\"rgb(1,2,3)\"/></svg>"))
                .isEmpty();
    }

    /** FE-029: 두더지 PNG는 정사각형, -160은 160×160, -80은 80×80, 로고는 210×80, 빈손 가로 그림은 320×180, 메일 땅굴 그림은 1280×392다(DESIGN.md §5.1). */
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
        assertSize(EMPTY_WIDE, 320, 180);
        for (String scene : MAIL_SCENES) {
            assertSize(scene, 1280, 392);
        }
    }

    /** FE-037·FE-042: 장면·땅 띠·언덕·굴 안 그림 SVG는 기획 원본과 바이트까지 같다(DESIGN.md §11.3·§11.8). */
    @Test
    void 장면_SVG는_기획_원본과_바이트까지_같다() throws Exception {
        for (Map.Entry<String, String> scene : SCENES.entrySet()) {
            assertThat(sha256("svg/" + scene.getKey())).as(scene.getKey()).isEqualTo(scene.getValue());
        }
    }

    static String sha256(String file) throws Exception {
        byte[] bytes = Files.readAllBytes(BRAND.resolve(file));
        return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
    }

    /** FE-068: 1200×630 RGB PNG이고 기획 원본과 바이트까지 같으며, 캐시 머리글이 다른 브랜드 PNG와 같다. */
    @Test
    void 링크_미리_보기_그림은_1200x630이고_기획_원본과_바이트까지_같다() throws Exception {
        assertSize(SHARE_CARD, 1200, 630);
        assertThat(ImageIO.read(BRAND.resolve("png/" + SHARE_CARD).toFile())
                        .getColorModel()
                        .hasAlpha())
                .isFalse();
        assertThat(sha256("png/" + SHARE_CARD)).isEqualTo(SHARE_CARD_SHA_256);
        var card = mvc.perform(get("/brand/png/" + SHARE_CARD)).andReturn().getResponse();
        var icon = mvc.perform(get("/brand/png/app-icon-512.png")).andReturn().getResponse();
        assertThat(card.getHeaders("Cache-Control")).isEqualTo(icon.getHeaders("Cache-Control"));
        assertThat(card.getHeaderNames()).containsExactlyInAnyOrderElementsOf(icon.getHeaderNames());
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
