package com.gitjoop.acceptance.design;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.assertj.core.api.SoftAssertions;
import org.jsoup.nodes.Element;
import org.junit.jupiter.api.Test;

/**
 * TE-014 기준 3·4: 웹 글꼴·바깥 주소, 브랜드 파일과 공개 화면 머리 (F-043, DEC-31, DEC-33, DESIGN.md §3.3·§5.1·§5.3·§5.4·§8.1,
 * 03-frontend-stack.md §3).
 *
 * <p>공개 화면은 W1·W2·W3·W8·W9·W10·W11·W12이다. 공개된 날 하나를 실제 하루 배치로 만든 뒤 연다.
 */
class WebAssetsAcceptanceTest extends DesignAcceptanceSupport {

    private static final LocalDate DAY = LocalDate.of(2026, 11, 25);

    /** 땅굴 디자인으로 옮긴 화면(gitjoop-docs#311). 화면을 옮기는 티켓이 자기 화면을 더한다. */
    private static final List<String> BURROW_SCREENS = List.of(
            "W1 첫 화면",
            "W2 구독 페이지",
            "W2 구독 페이지 (오류)",
            "W3 신청 결과 안내",
            "W4a 구독 확인",
            "W4 인증 완료",
            "W5 인증 만료·무효",
            "W6 수신 거부 확인",
            "W7 수신 거부 완료",
            "W8 날짜별 목록",
            "W9 날짜별 상세",
            "W10 레포 상세",
            "W11 개인정보 처리방침",
            "W12 찾을 수 없음",
            "W13 레포 아카이브",
            "W14 문의",
            "W15 문의를 보낸 뒤",
            "500 서버 오류");

    /** DESIGN.md §3.3 서버에 올린 글꼴 파일. */
    private static final List<String> FONTS = List.of(
            "/fonts/display-regular.woff2",
            "/fonts/web-regular.woff2",
            "/fonts/web-bold.woff2",
            "/fonts/mono-regular.woff2",
            "/fonts/mono-bold.woff2");

    /** DESIGN.md §3.3 글꼴 라이선스 전문. */
    private static final List<String> LICENSES =
            List.of("/fonts/OFL-Jua.txt", "/fonts/OFL-Pretendard.txt", "/fonts/OFL-JetBrainsMono.txt");

    /** DESIGN.md §11.3 분류 아이콘(Octicons) 라이선스 전문. */
    private static final String ICON_LICENSE = "/licenses/MIT-Octicons.txt";

    /** DESIGN.md §5.1·§5.2(FE-029): 가로형 로고와 두더지 자리 9개의 웹 SVG. */
    private static final List<String> BRAND_SVG = List.of(
            "/brand/svg/logo-horizontal.svg",
            "/brand/svg/mole-01-basic.svg",
            "/brand/svg/mole-02-excited.svg",
            "/brand/svg/mole-03-surprised.svg",
            "/brand/svg/mole-04-sleepy.svg",
            "/brand/svg/mole-08-relieved.svg",
            "/brand/svg/mole-09-cheering.svg",
            "/brand/svg/mole-10-crying.svg",
            "/brand/svg/mole-11-confused.svg",
            "/brand/svg/mole-12-empty.svg");

    /** DESIGN.md §5.4(파비콘·manifest)·§8.1(메일 로고·표정)에 나온 PNG. */
    private static final List<String> BRAND_PNG = List.of(
            "/brand/png/favicon-16.png",
            "/brand/png/favicon-32.png",
            "/brand/png/favicon-48.png",
            "/brand/png/apple-touch-icon-180.png",
            "/brand/png/app-icon-192.png",
            "/brand/png/app-icon-512.png",
            "/brand/png/logo-horizontal-2x.png",
            "/brand/png/mole-01-basic-80.png",
            "/brand/png/mole-03-surprised-80.png",
            "/brand/png/mole-09-cheering-80.png",
            "/brand/png/mole-04-sleepy-160.png",
            "/brand/png/mole-09-cheering-160.png");

    private static final Pattern FONT_FACE = Pattern.compile("@font-face\\s*\\{([^}]*)}");
    private static final Pattern URL = Pattern.compile("url\\(\\s*[\"']?([^\"')]+)[\"']?\\s*\\)");

    @Test
    void 기준3_글꼴_파일_5개와_라이선스_3개가_200이다() throws Exception {
        SoftAssertions soft = new SoftAssertions();
        for (String path : concat(FONTS, LICENSES)) {
            Page file = open(path);
            soft.assertThat(file.status()).as("[기준3] GET %s", path).isEqualTo(200);
        }
        soft.assertAll();
    }

    @Test
    void 분류_아이콘_라이선스가_200이고_저작권_표시와_허가_문구가_모두_있다() throws Exception {
        Page file = open(ICON_LICENSE);
        assertThat(file.status()).isEqualTo(200);
        assertThat(file.html())
                .startsWith(
                        "MIT License\n\nCopyright (c) 2026 GitHub Inc.\n\nPermission is hereby granted, free of charge,")
                .contains("The above copyright notice and this permission notice shall be included in all\ncopies")
                .contains("THE SOFTWARE IS PROVIDED \"AS IS\", WITHOUT WARRANTY OF ANY KIND")
                .endsWith("OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE\nSOFTWARE.\n");
    }

    @Test
    void 기준3_공개_화면에_http로_시작하는_스타일시트_스크립트_글꼴_그림_주소가_없고_font_face는_모두_fonts다() throws Exception {
        Map<String, Page> screens = publicScreens();

        SoftAssertions soft = new SoftAssertions();
        screens.forEach((name, page) -> {
            soft.assertThat(loadedAddresses(page))
                    .as("[기준3] %s의 스타일시트·스크립트·글꼴·그림 주소", name)
                    .isNotEmpty()
                    .noneMatch(WebAssetsAcceptanceTest::isExternal);
            List<String> fontSources = fontFaceSources(page);
            soft.assertThat(fontSources)
                    .as("[기준3] %s의 @font-face src", name)
                    .containsExactlyInAnyOrderElementsOf(FONTS)
                    .allMatch(src -> src.startsWith("/fonts/"));
        });
        soft.assertAll();
    }

    @Test
    void 기준3_바깥_주소_검사는_http_주소를_잡는다() {
        assertThat(isExternal("https://fonts.googleapis.com/css2?family=Jua")).isTrue();
        assertThat(isExternal("http://cdn.example.com/a.png")).isTrue();
        assertThat(isExternal("//cdn.jsdelivr.net/x.css")).isTrue();
        assertThat(isExternal("/brand/svg/logo-horizontal.svg")).isFalse();
    }

    @Test
    void 기준4_브랜드_SVG와_PNG와_manifest가_200이고_형식이_맞다() throws Exception {
        SoftAssertions soft = new SoftAssertions();
        for (String path : BRAND_SVG) {
            Page file = open(path);
            soft.assertThat(file.status()).as("[기준4] GET %s", path).isEqualTo(200);
            soft.assertThat(file.contentType()).as("[기준4] %s 형식", path).startsWith("image/svg+xml");
        }
        for (String path : BRAND_PNG) {
            Page file = open(path);
            soft.assertThat(file.status()).as("[기준4] GET %s", path).isEqualTo(200);
            soft.assertThat(file.contentType()).as("[기준4] %s 형식", path).isEqualTo("image/png");
        }
        Page manifest = open("/site.webmanifest");
        soft.assertThat(manifest.status()).as("[기준4] GET /site.webmanifest").isEqualTo(200);
        soft.assertThat(manifest.contentType()).as("[기준4] manifest 형식").startsWith("application/manifest+json");
        soft.assertThat(manifest.html())
                .as("[기준4] manifest 아이콘")
                .contains("/brand/png/app-icon-192.png", "/brand/png/app-icon-512.png");
        soft.assertAll();
    }

    @Test
    void 기준4_공개_화면_머리에_로고와_파비콘_manifest_링크가_있다() throws Exception {
        Map<String, Page> screens = publicScreens();

        SoftAssertions soft = new SoftAssertions();
        screens.forEach((name, page) -> {
            Element header = page.doc().selectFirst("header.site-header");
            soft.assertThat(header).as("[기준4] %s 머리", name).isNotNull();
            if (header == null) {
                return;
            }
            if (BURROW_SCREENS.contains(name)) {
                soft.assertThat(header.select("source"))
                        .as("[기준4] %s 머리 로고는 어두운 화면에서 어두운 로고", name)
                        .extracting(s -> s.attr("media") + " " + s.attr("srcset"))
                        .containsExactly("(prefers-color-scheme: dark) /brand/svg/logo-horizontal-dark.svg");
            } else {
                soft.assertThat(header.select("picture, source"))
                        .as("[기준4] %s 머리 로고는 밝은·어두운 화면 같은 그림", name)
                        .isEmpty();
            }
            Element img = header.selectFirst("a.logo img");
            soft.assertThat(img).as("[기준4] %s 로고 <img>", name).isNotNull();
            if (img != null) {
                soft.assertThat(img.attr("src")).isEqualTo("/brand/svg/logo-horizontal.svg");
                soft.assertThat(img.attr("alt")).as("로고 alt = theme.logoText").isEqualTo("깃줍");
                soft.assertThat(img.attr("width") + "×" + img.attr("height")).isEqualTo("105×40");
            }
            Element head = page.doc().head();
            for (String size : List.of("16", "32", "48")) {
                soft.assertThat(head.select("link[rel=icon][type=image/png][sizes=" + size + "x" + size + "]"))
                        .as("[기준4] %s 파비콘 %spx", name, size)
                        .extracting(e -> e.attr("href"))
                        .containsExactly("/brand/png/favicon-" + size + ".png");
            }
            soft.assertThat(head.select("link[rel=apple-touch-icon]"))
                    .as("[기준4] %s 홈 화면 아이콘", name)
                    .extracting(e -> e.attr("href"))
                    .containsExactly("/brand/png/apple-touch-icon-180.png");
            soft.assertThat(head.select("link[rel=manifest]"))
                    .as("[기준4] %s manifest", name)
                    .extracting(e -> e.attr("href"))
                    .containsExactly("/site.webmanifest");
        });
        soft.assertAll();
    }

    // ── 도우미 ──────────────────────────────────────────────────

    /** 땅굴로 옮긴 화면의 이름. 모든 공개 화면을 보는 {@link PublicScreensAcceptanceTest}도 이 목록을 쓴다. */
    static List<String> burrowScreens() {
        return BURROW_SCREENS;
    }

    /** 공개 화면 W1·W2·W3·W8·W9·W10·W11·W12. 공개된 날 하나를 실제 하루 배치로 만든다. */
    private Map<String, Page> publicScreens() throws Exception {
        data.activeSubscriber(SUBSCRIBER);
        runDay(DAY, normalDay());

        Map<String, Page> screens = new LinkedHashMap<>();
        screens.put("W1 첫 화면", open("/"));
        screens.put("W2 구독 페이지", open("/subscribe"));
        screens.put("W2 구독 페이지 (오류)", perform(post("/subscribe").param("email", "not-an-email")));
        screens.put("W3 신청 결과 안내", open("/subscribe/sent"));
        screens.put("W8 날짜별 목록", open("/archive/dates"));
        screens.put("W9 날짜별 상세", open("/archive/" + DAY));
        screens.put("W10 레포 상세", open("/repos/owner1/repo1"));
        screens.put("W11 개인정보 처리방침", open("/privacy"));
        screens.put("W12 찾을 수 없음", open("/archive/2020-01-01"));
        Map<String, String> views = Map.of(
                "W1 첫 화면", "pages/home",
                "W2 구독 페이지", "pages/subscribe",
                "W2 구독 페이지 (오류)", "pages/subscribe",
                "W3 신청 결과 안내", "pages/subscribe-sent",
                "W8 날짜별 목록", "pages/archive-list",
                "W9 날짜별 상세", "pages/archive-detail",
                "W10 레포 상세", "pages/repo",
                "W11 개인정보 처리방침", "pages/privacy",
                "W12 찾을 수 없음", "error/404");
        screens.forEach((name, page) -> assertThat(page.view()).as(name).isEqualTo(views.get(name)));
        return screens;
    }

    /** 화면이 불러오는 주소: {@code <link href>}(canonical 빼고), {@code <script src>}, {@code <img src>}, {@code <source srcset>}, 스타일 {@code url()}·{@code @import}. */
    private static List<String> loadedAddresses(Page page) {
        List<String> addresses = new ArrayList<>();
        page.doc().select("link[href]:not([rel=canonical])").forEach(e -> addresses.add(e.attr("href")));
        page.doc().select("script[src]").forEach(e -> addresses.add(e.attr("src")));
        page.doc().select("img[src]").forEach(e -> addresses.add(e.attr("src")));
        page.doc().select("source[srcset]").forEach(e -> addresses.add(e.attr("srcset")));
        page.doc().select("[style]").forEach(e -> addresses.addAll(urls(e.attr("style"))));
        page.doc().select("style").forEach(e -> {
            String css = e.data();
            addresses.addAll(urls(css));
            Matcher imports = Pattern.compile("@import\\s+[\"']([^\"']+)[\"']").matcher(css);
            while (imports.find()) {
                addresses.add(imports.group(1));
            }
        });
        return addresses;
    }

    private static List<String> fontFaceSources(Page page) {
        List<String> sources = new ArrayList<>();
        for (Element style : page.doc().select("style")) {
            Matcher face = FONT_FACE.matcher(style.data());
            while (face.find()) {
                Matcher src = Pattern.compile("src\\s*:([^;]*);").matcher(face.group(1));
                assertThat(src.find()).as("@font-face에 src가 있다").isTrue();
                sources.addAll(urls(src.group(1)));
            }
        }
        return sources;
    }

    private static List<String> urls(String css) {
        List<String> found = new ArrayList<>();
        Matcher m = URL.matcher(css);
        while (m.find()) {
            found.add(m.group(1).trim());
        }
        return found;
    }

    private static boolean isExternal(String address) {
        String a = address.trim().toLowerCase(Locale.ROOT);
        return a.startsWith("http") || a.startsWith("//");
    }

    private static List<String> concat(List<String> a, List<String> b) {
        List<String> all = new ArrayList<>(a);
        all.addAll(b);
        return all;
    }
}
