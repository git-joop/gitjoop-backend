package com.gitjoop.acceptance.design;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import com.gitjoop.acceptance.support.MailLinks;
import jakarta.servlet.RequestDispatcher;
import java.io.IOException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.stream.Collectors;
import org.assertj.core.api.SoftAssertions;
import org.jsoup.nodes.Element;
import org.jsoup.select.Elements;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;
import org.springframework.test.context.ActiveProfiles;

/**
 * TE-026: 실제 배치·구독 흐름으로 연 모든 공개 화면의 꼬리말, 머리의 웹 아카이브 링크, {@code <body>}의 {@code burrow}
 * (F-029, F-030, F-048, DEC-44, 04-ui-design.md §7.0, DESIGN.md §11.2).
 *
 * <p>연 화면이 {@code templates/pages}·{@code templates/error}를 모두 덮는지도 함께 본다. 땅굴로 옮긴 화면의 목록은
 * {@link WebAssetsAcceptanceTest#burrowScreens()} 하나이고, 화면을 옮기는 티켓이 거기에 자기 화면을 더한다.
 */
@DisplayName("모든 공개 화면의 머리·꼬리말·burrow")
@ActiveProfiles("local")
class PublicScreensAcceptanceTest extends DesignAcceptanceSupport {

    private static final LocalDate DAY = LocalDate.of(2026, 12, 1);
    private static final String READER = "screens-reader@example.com";

    private static final String FOOTER_TEXT =
            "깃줍은 GitHub Trending에서 주운 저장소를 아침 8시에 한국어 메일로 보내 드려요. 수신 거부는 받으신 메일의 링크에서 할 수 있어요.";

    private static final List<String> FOOTER_LINKS =
            List.of("저장소 아카이브 → /archive", "날짜별 소개 → /archive/dates", "구독하기 → /subscribe", "개인정보 처리방침 → /privacy");

    @Test
    @DisplayName("TE-026 (F-030): 모든 공개 화면의 꼬리말은 하나이고 안내 문구와 링크 4개가 같다")
    void footerIsTheSameEverywhere() throws Exception {
        SoftAssertions soft = new SoftAssertions();
        publicScreens().forEach((name, page) -> {
            Elements footers = page.doc().select("footer");
            soft.assertThat(footers).as("%s 꼬리말 수", name).hasSize(1);
            soft.assertThat(footers.select("p").eachText())
                    .as("%s 꼬리말 문구", name)
                    .containsExactly(FOOTER_TEXT);
            soft.assertThat(links(footers)).as("%s 꼬리말 링크", name).isEqualTo(FOOTER_LINKS);
        });
        soft.assertAll();
    }

    @Test
    @DisplayName("TE-026 (F-029, F-048): 모든 공개 화면의 머리에 레포 아카이브와 날짜별 소개로 가는 링크가 있다")
    void headerLinksToTheArchiveEverywhere() throws Exception {
        SoftAssertions soft = new SoftAssertions();
        publicScreens()
                .forEach((name, page) -> soft.assertThat(links(page.doc().select("header.site-header")))
                        .as("%s 머리 링크", name)
                        .contains("저장소 아카이브 → /archive", "날짜별 소개 → /archive/dates"));
        soft.assertAll();
    }

    @Test
    @DisplayName("TE-026 (DEC-44): body에 burrow가 있는 화면은 땅굴로 옮긴 화면뿐이다")
    void burrowIsOnlyOnMovedScreens() throws Exception {
        Map<String, Page> screens = publicScreens();
        assertThat(screens.keySet()).as("옮긴 화면 목록의 이름").containsAll(WebAssetsAcceptanceTest.burrowScreens());
        Set<String> moved = WebAssetsAcceptanceTest.burrowScreens().stream()
                .map(name -> screens.get(name).view())
                .collect(Collectors.toSet());

        SoftAssertions soft = new SoftAssertions();
        screens.forEach((name, page) -> soft.assertThat(page.doc().body().hasClass("burrow"))
                .as("%s(%s) body의 burrow", name, page.view())
                .isEqualTo(moved.contains(page.view())));
        soft.assertAll();
    }

    @Test
    @DisplayName("TE-028 (F-043, DEC-33): 모든 공개 화면이 부르는 그림 주소(밝은·어두운 화면, 넓은·좁은 화면)는 모두 200이고 그림이다")
    void everyImageAddressIsServed() throws Exception {
        Map<String, String> addresses = new LinkedHashMap<>();
        publicScreens().forEach((name, page) -> {
            List<String> images = imageAddresses(page);
            assertThat(images).as("%s 그림 주소", name).isNotEmpty();
            images.forEach(address -> addresses.putIfAbsent(address, name));
        });

        SoftAssertions soft = new SoftAssertions();
        for (Map.Entry<String, String> image : addresses.entrySet()) {
            Page file = open(image.getKey());
            soft.assertThat(file.status())
                    .as("GET %s (%s)", image.getKey(), image.getValue())
                    .isEqualTo(200);
            soft.assertThat(file.contentType())
                    .as("%s 형식 (%s)", image.getKey(), image.getValue())
                    .startsWith("image/");
        }
        soft.assertAll();
    }

    // ── 도우미 ──────────────────────────────────────────────────

    /** 공개 화면 전부. 이름은 {@link WebAssetsAcceptanceTest}와 같고, 같은 템플릿의 다른 상태는 괄호로 나눈다. */
    private Map<String, Page> publicScreens() throws Exception {
        Map<String, Page> screens = new LinkedHashMap<>();
        screens.put("W1 첫 화면 (공개된 날 없음)", open("/"));
        screens.put("W8 날짜별 목록 (빈 목록)", open("/archive/dates"));
        screens.put("W13 레포 아카이브 (빈 아카이브)", open("/archive"));

        String unsubscribeToken = data.activeSubscriber(SUBSCRIBER).getUnsubscribeToken();
        runDay(DAY, normalDay());
        Matcher verify = MailLinks.VERIFY_URL.matcher(verificationMail(READER).text());
        assertThat(verify.find()).as("인증 메일의 인증 주소").isTrue();
        String verifyToken = verify.group(1);

        screens.put("W1 첫 화면", open("/"));
        screens.put("W2 구독 페이지", open("/subscribe"));
        screens.put("W2 구독 페이지 (오류)", perform(post("/subscribe").param("email", "not-an-email")));
        screens.put("W3 신청 결과 안내", open("/subscribe/sent"));
        screens.put("W4a 구독 확인", open("/subscribe/verify?token=" + verifyToken));
        screens.put("W4 인증 완료", perform(post("/subscribe/verify").param("token", verifyToken)));
        screens.put("W5 인증 만료·무효", open("/subscribe/verify?token=unknown"));
        screens.put("W6 수신 거부 확인", open("/unsubscribe?token=" + unsubscribeToken));
        screens.put("W7 수신 거부 완료", open("/unsubscribe/done"));
        screens.put("W8 날짜별 목록", open("/archive/dates"));
        screens.put("W9 날짜별 상세", open("/archive/" + DAY));
        screens.put("W10 레포 상세", open("/repos/owner1/repo1"));
        screens.put("W11 개인정보 처리방침", open("/privacy"));
        screens.put("W12 찾을 수 없음", open("/archive/2020-01-01"));
        screens.put("W13 레포 아카이브", open("/archive"));
        screens.put("W13 레포 아카이브 (결과 없음)", open("/archive?q=zzz-no-such-repo"));
        screens.put("W14 문의", open("/contact"));
        screens.put("W15 문의를 보낸 뒤", open("/contact/sent"));
        screens.put(
                "500 서버 오류",
                perform(get("/error")
                        .requestAttr(RequestDispatcher.ERROR_STATUS_CODE, 500)
                        .requestAttr(RequestDispatcher.ERROR_EXCEPTION, new IllegalStateException("boom"))));

        Set<String> opened = screens.values().stream().map(Page::view).collect(Collectors.toSet());
        assertThat(opened).as("연 화면이 공개 화면 템플릿을 모두 덮는다").isEqualTo(publicTemplates());
        return screens;
    }

    private static Set<String> publicTemplates() throws IOException {
        Set<String> names = new TreeSet<>();
        for (String folder : List.of("pages", "error")) {
            Arrays.stream(new PathMatchingResourcePatternResolver()
                            .getResources("classpath*:templates/" + folder + "/*.html"))
                    .map(file -> String.valueOf(file.getFilename()))
                    .forEach(file -> names.add(folder + "/" + file.substring(0, file.length() - ".html".length())));
        }
        return names;
    }

    private static List<String> imageAddresses(Page page) {
        List<String> addresses = new ArrayList<>(page.doc().select("img").eachAttr("src"));
        addresses.addAll(page.doc().select("source").eachAttr("srcset"));
        addresses.addAll(
                page.doc().select("link[rel=icon], link[rel=apple-touch-icon]").eachAttr("href"));
        return addresses;
    }

    private static List<String> links(Elements roots) {
        return roots.select("a[href]").stream()
                .map((Element a) -> a.text() + " → " + a.attr("href"))
                .toList();
    }
}
