package com.gitjoop.acceptance.design;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

import com.gitjoop.acceptance.support.MailLinks;
import jakarta.servlet.RequestDispatcher;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.assertj.core.api.SoftAssertions;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.test.web.servlet.MvcResult;

/**
 * TE-024 시나리오 4~7: 자리가 정해진 표정, 그림 파일(웹 SVG·메일 PNG), 어두운 화면 두더지 판, 앱이 내주는 색 변수의 대비 (F-043, DEC-31, DEC-33,
 * DESIGN.md §2.2·§5.1·§5.2·§5.3·§8.1, 04-ui-design.md §4.7·§7.4·§7.5·§7.9·§8.3, 06-code-rules.md W-5).
 *
 * <p>화면은 {@code MockMvc}로 앱 전체에 요청해 렌더링된 HTML을 본다. 메일은 실제 하루 배치(정기 메일)와 실제 구독 흐름(인증·환영 메일)으로 받은 것이다.
 * 노트북에 GitHub 로고가 보이지 않는지는 사람이 보는 확인(W12 스크린샷·메일 로고)이고, 여기서는 그림 파일의 {@code <path>}가 기획 원본과 같은지를 본다.
 */
class CharacterAssetsAcceptanceTest extends DesignAcceptanceSupport {

    private static final LocalDate DAY = LocalDate.of(2026, 12, 1);
    private static final String READER = "assets-reader@example.com";

    private static final String MAIL_PNG = MailLinks.BASE_URL + "/brand/png/";
    private static final String WEB_MOLE = "/brand/svg/mole-";

    /**
     * gitjoop-docs {@code planning/brand/mole/11_404_confused.svg}·{@code 01_basic_laptop.svg}(GitHub 로고를 뺀 원본)의 {@code <path …>} 태그를
     * 문서 순서대로 줄바꿈으로 이은 글의 SHA-256 (2026-12-16 gitjoop-docs main {@code f15d1b7}에서 잼). 개수는 38·32.
     */
    private static final String CONFUSED_PATHS_SHA256 =
            "50601b1677e3f4c59e3589ef22d858f009c5a517dc5b38a0bc5e39a78c219095";

    private static final String BASIC_PATHS_SHA256 = "39571f6b18efcf1a6b8c3cd9d46e5eaeda5ee2c3b30fe636192c5f2b0a886549";

    private static final Pattern PATH_TAG = Pattern.compile("<path[^>]*>");
    private static final Pattern VIEW_BOX = Pattern.compile("<svg\\b[^>]*\\bviewBox=\"([^\"]+)\"");

    /** 쓰지 않는 05·06·07 자리 (DESIGN.md §5.2). */
    private static final List<String> UNUSED = List.of("mole-05-shy", "mole-06-love", "mole-07-thinking");

    private static final double MIN_CONTRAST = 4.5;

    // ── 시나리오 4 ─────────────────────────────────────────────

    @Test
    @DisplayName("TE-024 시나리오4 (DEC-33, F-043): 웹 화면의 자리 표정(W1·W4·W8·W12·W13·500)과 W7 그림 없음, 웹 머리 로고 SVG 105×40")
    void scenario4WebPlacedFaces() throws Exception {
        Map<String, Page> screens = new LinkedHashMap<>();
        screens.put("W8 날짜별 목록 (빈 목록)", open("/archive/dates"));
        screens.put("W13 레포 아카이브 (빈 아카이브)", open("/archive"));
        data.activeSubscriber(SUBSCRIBER);
        runDay(DAY, normalDay());
        screens.put("W1 첫 화면", open("/"));
        screens.put("W4 인증 완료", subscribeAndVerify(READER));
        screens.put("W7 수신 거부 완료", open("/unsubscribe/done"));
        screens.put("W12 찾을 수 없음", open("/archive/2020-01-01"));
        screens.put("W13 레포 아카이브 (결과 없음)", open("/archive?q=zzz-no-such-repo"));
        screens.put(
                "500 서버 오류",
                perform(get("/error")
                        .requestAttr(RequestDispatcher.ERROR_STATUS_CODE, 500)
                        .requestAttr(RequestDispatcher.ERROR_EXCEPTION, new IllegalStateException("boom"))));

        SoftAssertions soft = new SoftAssertions();
        expectOnly(soft, screens, "W8 날짜별 목록 (빈 목록)", "mole-04-sleepy");
        expectOnly(soft, screens, "W13 레포 아카이브 (빈 아카이브)", "mole-04-sleepy");
        expectOnly(soft, screens, "W4 인증 완료", "mole-09-cheering");
        expectOnly(soft, screens, "W12 찾을 수 없음", "mole-11-confused");
        expectOnly(soft, screens, "W13 레포 아카이브 (결과 없음)", "mole-12-empty");
        expectOnly(soft, screens, "500 서버 오류", "mole-10-crying");
        soft.assertThat(moles(screens.get("W7 수신 거부 완료")))
                .as("W7 수신 거부 완료 두더지 그림")
                .isEmpty();

        List<String> home = moles(screens.get("W1 첫 화면"));
        soft.assertThat(home).as("W1 첫 화면 두더지 그림").isNotEmpty();
        if (!home.isEmpty()) {
            soft.assertThat(home)
                    .as("W1 두더지 그림: 판 1~3위, 땅굴 장면(기본), 4~10위, 끝 칸(졸림), 소개 글(1위), 맨 아래(응원)")
                    .containsExactly(
                            "mole-09-cheering alt=\"오늘의 1위\"",
                            "mole-02-excited alt=\"\"",
                            "mole-03-surprised alt=\"\"",
                            "mole-01-basic alt=\"\"",
                            "mole-01-basic alt=\"\"",
                            "mole-08-relieved alt=\"\"",
                            "mole-04-sleepy alt=\"\"",
                            "mole-03-surprised alt=\"\"",
                            "mole-02-excited alt=\"\"",
                            "mole-01-basic alt=\"\"",
                            "mole-08-relieved alt=\"\"",
                            "mole-04-sleepy alt=\"\"",
                            "mole-09-cheering alt=\"오늘의 1위\"",
                            "mole-09-cheering alt=\"\"");
            soft.assertThat(home.getLast()).as("W1 맨 아래 표정(응원)").isEqualTo("mole-09-cheering alt=\"\"");
        }

        screens.forEach((name, page) -> {
            Element header = page.doc().selectFirst("header");
            soft.assertThat(header).as("%s 머리", name).isNotNull();
            if (header != null) {
                soft.assertThat(header.select("img").stream()
                                .map(img -> img.attr("src") + " " + img.attr("width") + "×" + img.attr("height")
                                        + " alt=\"" + img.attr("alt") + "\"")
                                .toList())
                        .as("%s 머리 로고", name)
                        .containsExactly("/brand/svg/logo-horizontal.svg 105×40 alt=\"깃줍\"");
            }
        });
        soft.assertAll();
    }

    @Test
    @DisplayName(
            "TE-024 시나리오4 (DEC-33, F-042, F-043): 정기 메일 졸린 땅굴 그림, 환영 메일 응원 땅굴 그림, 인증 메일 기본 땅굴 그림(모두 640×196), 메일 로고 PNG 105×40")
    void scenario4MailHeads() throws Exception {
        data.activeSubscriber(SUBSCRIBER);
        runDay(DAY, normalDay());
        Map<String, Document> mails = mails();

        SoftAssertions soft = new SoftAssertions();
        mails.forEach((name, doc) -> {
            List<Element> images = doc.select("img");
            soft.assertThat(images).as("%s 그림", name).isNotEmpty();
            if (!images.isEmpty()) {
                soft.assertThat(describe(images.getFirst()))
                        .as("%s 첫 그림 = 머리 로고", name)
                        .isEqualTo(MAIL_PNG + "logo-horizontal-2x.png 105×40 alt=\"깃줍\"");
            }
            soft.assertThat(doc.select("img[src*=logo]").stream()
                            .map(this::describe)
                            .toList())
                    .as("%s 로고는 머리에 하나", name)
                    .containsExactly(MAIL_PNG + "logo-horizontal-2x.png 105×40 alt=\"깃줍\"");
        });
        soft.assertThat(describe(mails.get("정기 메일").select("img").get(1)))
                .as("정기 메일 땅굴 그림(졸림)")
                .isEqualTo(MAIL_PNG + "scene-mail-sleepy.png 640×196 alt=\"좋은 아침이에요\"");
        soft.assertThat(describe(mails.get("환영 메일").select("img").get(1)))
                .as("환영 메일 땅굴 그림(응원)")
                .isEqualTo(MAIL_PNG + "scene-mail-cheering.png 640×196 alt=\"환영해요\"");
        soft.assertThat(mails.get("인증 메일").select("img").stream()
                        .skip(1)
                        .map(this::describe)
                        .toList())
                .as("인증 메일 로고 뒤 그림은 땅굴 그림(기본) 하나")
                .containsExactly(MAIL_PNG + "scene-mail-basic.png 640×196 alt=\"반가워요\"");
        soft.assertAll();
    }

    // ── 시나리오 5 ─────────────────────────────────────────────

    @Test
    @DisplayName(
            "TE-024 시나리오5 (DEC-33, W-5): 웹 <img>의 /brand/는 모두 SVG, 메일 <img>는 모두 기준 주소의 PNG이고, 나온 주소를 GET하면 200에 맞는 형식이며 웹 두더지 viewBox는 정사각형")
    void scenario5ImageFiles() throws Exception {
        data.activeSubscriber(SUBSCRIBER);
        runDay(DAY, normalDay());
        runDay(DAY.plusDays(1), normalDay());
        Map<String, Document> mails = mails();
        Map<String, Page> screens = new LinkedHashMap<>();
        screens.put("W1 첫 화면", open("/"));
        screens.put("W4 인증 완료", subscribeAndVerify("assets-second@example.com"));
        screens.put("W8 날짜별 목록", open("/archive/dates"));
        screens.put("W9 날짜별 상세 (0개인 날)", open("/archive/" + DAY.plusDays(1)));
        screens.put("W9 날짜별 상세", open("/archive/" + DAY));
        screens.put("W10 레포 상세", open("/repos/owner1/repo1"));
        screens.put("W12 찾을 수 없음", open("/archive/2020-01-01"));
        screens.put("W13 레포 아카이브 (결과 없음)", open("/archive?q=zzz-no-such-repo"));
        screens.put(
                "500 서버 오류",
                perform(get("/error")
                        .requestAttr(RequestDispatcher.ERROR_STATUS_CODE, 500)
                        .requestAttr(RequestDispatcher.ERROR_EXCEPTION, new IllegalStateException("boom"))));

        SoftAssertions soft = new SoftAssertions();
        Map<String, String> webImages = new LinkedHashMap<>();
        screens.forEach((name, page) -> {
            for (Element img : page.doc().select("img[src*=/brand/]")) {
                String src = img.attr("src");
                soft.assertThat(src).as("%s <img> %s", name, src).matches("/brand/svg/[a-z0-9-]+\\.svg");
                webImages.putIfAbsent(src, name);
            }
        });
        soft.assertThat(webImages.keySet()).as("웹 화면 /brand/ 그림").contains("/brand/svg/logo-horizontal.svg");
        Map<String, String> mailImages = new LinkedHashMap<>();
        mails.forEach((name, doc) -> {
            for (Element img : doc.select("img")) {
                String src = img.attr("src");
                soft.assertThat(src).as("%s <img> %s", name, src).matches(Pattern.quote(MAIL_PNG) + "[a-z0-9-]+\\.png");
                mailImages.putIfAbsent(src, name);
            }
        });

        for (Map.Entry<String, String> e : webImages.entrySet()) {
            Page file = open(e.getKey());
            soft.assertThat(file.status())
                    .as("GET %s (%s)", e.getKey(), e.getValue())
                    .isEqualTo(200);
            soft.assertThat(file.contentType())
                    .as("%s 형식 (%s)", e.getKey(), e.getValue())
                    .startsWith("image/svg+xml");
            if (e.getKey().startsWith(WEB_MOLE)) {
                soft.assertThat(viewBox(file.html()))
                        .as("%s viewBox 너비·높이 (%s)", e.getKey(), e.getValue())
                        .satisfies(box -> assertThat(box[2]).isEqualTo(box[3]));
            }
        }
        for (Map.Entry<String, String> e : mailImages.entrySet()) {
            String path = e.getKey().substring(MailLinks.BASE_URL.length());
            MvcResult file = mvc.perform(get(path)).andReturn();
            soft.assertThat(file.getResponse().getStatus())
                    .as("GET %s (%s)", path, e.getValue())
                    .isEqualTo(200);
            soft.assertThat(file.getResponse().getContentType())
                    .as("%s 형식 (%s)", path, e.getValue())
                    .isEqualTo("image/png");
        }
        soft.assertAll();
    }

    @Test
    @DisplayName(
            "TE-024 시나리오5 (DEC-33): 갸우뚱·기본 두더지 SVG의 <path>가 GitHub 로고를 뺀 기획 원본과 같고, 로고 안 두더지는 기본 두더지이며, 05·06·07 자리는 404")
    void scenario5OriginalDrawings() throws Exception {
        String confused = svg("/brand/svg/mole-11-confused.svg");
        String basic = svg("/brand/svg/mole-01-basic.svg");
        String excited = svg("/brand/svg/mole-02-excited.svg");
        String logo = svg("/brand/svg/logo-horizontal.svg");

        SoftAssertions soft = new SoftAssertions();
        soft.assertThat(paths(confused)).as("mole-11-confused.svg <path> 수").hasSize(38);
        soft.assertThat(sha256(String.join("\n", paths(confused))))
                .as("mole-11-confused.svg <path> = planning/brand/mole/11_404_confused.svg")
                .isEqualTo(CONFUSED_PATHS_SHA256);
        soft.assertThat(paths(basic)).as("mole-01-basic.svg <path> 수").hasSize(32);
        soft.assertThat(sha256(String.join("\n", paths(basic))))
                .as("mole-01-basic.svg <path> = planning/brand/mole/01_basic_laptop.svg")
                .isEqualTo(BASIC_PATHS_SHA256);
        soft.assertThat(confused)
                .as("mole-11-confused.svg 바이트 ≠ mole-02-excited.svg")
                .isNotEqualTo(excited);
        soft.assertThat(basic).as("mole-01-basic.svg 바이트 ≠ mole-02-excited.svg").isNotEqualTo(excited);
        soft.assertThat(paths(logo))
                .as("웹 로고 logo-horizontal.svg 안의 두더지 <path> = mole-01-basic.svg <path>")
                .containsSubsequence(paths(basic));
        soft.assertThat(paths(logo))
                .as("웹 로고 안에 mole-02-excited <path>가 없다")
                .doesNotContainAnyElementsOf(paths(excited));

        for (String file : UNUSED) {
            for (String path : List.of(
                    "/brand/svg/" + file + ".svg",
                    "/brand/png/" + file + ".png",
                    "/brand/png/" + file + "-80.png",
                    "/brand/png/" + file + "-160.png")) {
                soft.assertThat(open(path).status()).as("쓰지 않는 자리 GET %s", path).isEqualTo(404);
            }
        }
        soft.assertAll();
    }

    // ── 시나리오 6 ─────────────────────────────────────────────

    @Test
    @DisplayName(
            "TE-024 시나리오6 (DEC-31, DESIGN.md §5.3): 공개 CSS에서 --mascot-bg는 prefers-color-scheme: dark 안에서만 쓰이고, 메일 두더지에는 판 배경이 없다")
    void scenario6DarkPlate() throws Exception {
        data.activeSubscriber(SUBSCRIBER);
        runDay(DAY, normalDay());
        Page home = open("/");
        Map<String, String> sheets = new LinkedHashMap<>();
        for (Element link : home.doc().select("link[rel=stylesheet]")) {
            String href = link.attr("href");
            Page css = open(href);
            assertThat(css.status()).as("GET %s", href).isEqualTo(200);
            sheets.put(href, css.html());
        }
        int i = 0;
        for (Element style : home.doc().select("style")) {
            sheets.put("W1 <style> " + ++i, style.data());
        }

        SoftAssertions soft = new SoftAssertions();
        int uses = 0;
        for (Map.Entry<String, String> sheet : sheets.entrySet()) {
            for (List<String> blocks : mascotBgUses(sheet.getValue())) {
                uses++;
                soft.assertThat(blocks)
                        .as("%s의 var(--mascot-bg)를 감싼 블록", sheet.getKey())
                        .anyMatch(h -> h.replaceAll("\\s+", "").startsWith("@media(prefers-color-scheme:dark)"));
            }
        }
        soft.assertThat(uses).as("공개 CSS의 var(--mascot-bg) 쓰임 수").isPositive();

        mails().forEach((name, doc) -> {
            for (Element img : doc.select("img[src*=/brand/png/mole-]")) {
                for (Element plate : List.of(img, img.parent())) {
                    String style = plate.attr("style").toLowerCase(Locale.ROOT);
                    soft.assertThat(style)
                            .as("%s %s <%s> 판 배경", name, img.attr("src"), plate.tagName())
                            .doesNotContain("background");
                    soft.assertThat(plate.hasAttr("bgcolor"))
                            .as("%s %s <%s> bgcolor", name, img.attr("src"), plate.tagName())
                            .isFalse();
                }
            }
        });
        soft.assertAll();
    }

    @Test
    void 시나리오6_mascot_bg_검사는_dark_밖에서_쓴_것을_잡는다() {
        List<List<String>> uses = mascotBgUses("""
                .a { background: var(--mascot-bg); }
                @media (min-width: 40em) { .b { background: var(--mascot-bg); } }
                @media (prefers-color-scheme: dark) { .c { background: var(--mascot-bg); } }
                """);
        assertThat(uses).hasSize(3);
        assertThat(uses.get(0)).containsExactly(".a");
        assertThat(uses.get(1)).containsExactly("@media (min-width: 40em)", ".b");
        assertThat(uses.get(2)).containsExactly("@media (prefers-color-scheme: dark)", ".c");
    }

    // ── 시나리오 7 ─────────────────────────────────────────────

    @Test
    @DisplayName("TE-024 시나리오7 (DEC-31, DESIGN.md §2.2): 앱이 내주는 :root 변수(밝은·어두운)로 잰 쌍이 모두 4.5:1 이상")
    void scenario7Contrast() throws Exception {
        String html = open("/").html();
        Map<String, Map<String, String>> schemes = new LinkedHashMap<>();
        schemes.put("밝은 :root", lightRootVariables(html));
        schemes.put("어두운 :root", darkRootVariables(html));

        SoftAssertions soft = new SoftAssertions();
        schemes.forEach((scheme, vars) -> {
            for (String[] pair : ThemeTokenAcceptanceTest.pairs()) {
                String fg = vars.get(pair[0]);
                String bg = vars.get(pair[1]);
                soft.assertThat(fg).as("W1 %s --%s", scheme, pair[0]).isNotNull();
                soft.assertThat(bg).as("W1 %s --%s", scheme, pair[1]).isNotNull();
                if (fg == null || bg == null) {
                    continue;
                }
                double ratio = ThemeTokenAcceptanceTest.contrast(fg, bg);
                soft.assertThat(ratio)
                        .as("W1 %s --%s %s / --%s %s = %.2f:1", scheme, pair[0], fg, pair[1], bg, ratio)
                        .isGreaterThanOrEqualTo(MIN_CONTRAST);
            }
        });
        soft.assertAll();
    }

    // ── 도우미 ──────────────────────────────────────────────────

    /** 정기 메일(그날 {@link #SUBSCRIBER}), 인증 메일과 환영 메일({@link #READER}). 그날은 이미 돌린 뒤 부른다. */
    private Map<String, Document> mails() throws Exception {
        Map<String, Document> mails = new LinkedHashMap<>();
        mails.put("정기 메일", Jsoup.parse(dailyMailOn(DAY).html()));
        subscribeAndVerify(READER);
        mails.put(
                "인증 메일", Jsoup.parse(mailSender.sentTo(READER).getFirst().mail().html()));
        mails.put("환영 메일", Jsoup.parse(welcomeMail(READER).html()));
        return mails;
    }

    private String describe(Element img) {
        return img.attr("src") + " " + img.attr("width") + "×" + img.attr("height") + " alt=\"" + img.attr("alt")
                + "\"";
    }

    /** 화면의 두더지 그림: {@code mole-…} 자리와 대체 글, 문서 순서. */
    private static List<String> moles(Page page) {
        return page.doc().select("img[src^=" + WEB_MOLE + "]").stream()
                .map(img -> {
                    String src = img.attr("src");
                    return src.substring("/brand/svg/".length(), src.length() - ".svg".length()) + " alt=\""
                            + img.attr("alt") + "\"";
                })
                .toList();
    }

    private static void expectOnly(SoftAssertions soft, Map<String, Page> screens, String name, String file) {
        soft.assertThat(moles(screens.get(name))).as("%s 두더지 그림(자리·대체 글)", name).containsExactly(file + " alt=\"\"");
    }

    private String svg(String path) throws Exception {
        MvcResult result =
                mvc.perform(get(path).header(HttpHeaders.HOST, "localhost")).andReturn();
        assertThat(result.getResponse().getStatus()).as("GET %s", path).isEqualTo(200);
        return result.getResponse().getContentAsString(StandardCharsets.UTF_8);
    }

    private static List<String> paths(String svg) {
        List<String> found = new ArrayList<>();
        Matcher m = PATH_TAG.matcher(svg);
        while (m.find()) {
            found.add(m.group());
        }
        return found;
    }

    private static double[] viewBox(String svg) {
        Matcher m = VIEW_BOX.matcher(svg);
        assertThat(m.find()).as("<svg viewBox>").isTrue();
        String[] parts = m.group(1).trim().split("[\\s,]+");
        assertThat(parts).as("viewBox 값 4개: %s", m.group(1)).hasSize(4);
        double[] box = new double[4];
        for (int i = 0; i < 4; i++) {
            box[i] = Double.parseDouble(parts[i]);
        }
        return box;
    }

    private static String sha256(String text) {
        try {
            return HexFormat.of()
                    .formatHex(MessageDigest.getInstance("SHA-256").digest(text.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    /** CSS에서 {@code var(--mascot-bg)}가 쓰인 자리마다, 그 자리를 감싼 블록 머리(바깥부터)들. 주석은 뺀다. */
    static List<List<String>> mascotBgUses(String css) {
        String text = css.replaceAll("(?s)/\\*.*?\\*/", "");
        List<List<String>> uses = new ArrayList<>();
        List<String> stack = new ArrayList<>();
        int headStart = 0;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c == '{') {
                stack.add(text.substring(headStart, i).replaceAll(".*[;}]", "").trim());
                headStart = i + 1;
            } else if (c == '}') {
                if (!stack.isEmpty()) {
                    stack.removeLast();
                }
                headStart = i + 1;
            } else if (c == ';') {
                headStart = i + 1;
            } else if (text.startsWith("var(--mascot-bg", i)) {
                uses.add(List.copyOf(stack));
            }
        }
        return uses;
    }

    /** 웹 공통 {@code <head>}의 어두운 {@code :root} 변수({@code @media (prefers-color-scheme: dark)} 안). */
    private static Map<String, String> darkRootVariables(String html) {
        Matcher dark = Pattern.compile("@media\\s*\\(prefers-color-scheme:\\s*dark\\)\\s*\\{\\s*:root\\s*\\{([^}]*)}")
                .matcher(html);
        assertThat(dark.find()).as("공통 <head>의 어두운 :root 블록").isTrue();
        Map<String, String> vars = new LinkedHashMap<>();
        Matcher v = Pattern.compile("--([a-z0-9-]+):\\s*([^;]+);").matcher(dark.group(1));
        while (v.find()) {
            vars.put(v.group(1), v.group(2).trim());
        }
        assertThat(vars).as("어두운 :root 변수").isNotEmpty();
        return vars;
    }
}
