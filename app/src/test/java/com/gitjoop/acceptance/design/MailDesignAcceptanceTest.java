package com.gitjoop.acceptance.design;

import static org.assertj.core.api.Assertions.assertThat;

import com.gitjoop.acceptance.support.MailLinks;
import com.gitjoop.mail.send.OutgoingMail;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.assertj.core.api.SoftAssertions;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.jsoup.select.Elements;
import org.junit.jupiter.api.Test;

/**
 * TE-014 기준 6·7: 정기·인증 메일의 자동 조건과 메일 그림 (F-043, DEC-33, DESIGN.md §8·§8.1, 03-frontend-stack.md §4).
 *
 * <p>정기 메일은 실제 하루 배치로 구독자에게 보낸 것, 인증 메일은 {@code POST /subscribe}로 받은 것이다. 메일 그림이 실제 메일 앱에서 보이는지는
 * 보지 않는다(운영 서버 미리보기 메일로 운영자가 확인, 03 §4).
 */
class MailDesignAcceptanceTest extends DesignAcceptanceSupport {

    private static final LocalDate YESTERDAY = LocalDate.of(2026, 11, 24);
    private static final LocalDate TODAY = LocalDate.of(2026, 11, 25);

    private static final String PNG_PREFIX = MailLinks.BASE_URL + "/brand/png/";

    /**
     * DESIGN.md §8 "없음" 목록 (03-frontend-stack.md §4: style·link·script·CSS 변수·@media·SVG, 웹 글꼴)과 DESIGN.md §8.1 끝 줄
     * ({@code srcset}·배경 그림·그림 지도).
     */
    private static final List<String> FORBIDDEN = List.of(
            "<style",
            "<link",
            "<script",
            "var(--",
            "@media",
            "<svg",
            ".svg",
            "@font-face",
            "srcset",
            "background-image",
            "<map");

    private static final Pattern HEX = Pattern.compile("#([0-9a-fA-F]+)\\b");

    /** Gmail 잘림 한도 (DESIGN.md §8.1). */
    private static final int MAX_BYTES = 102 * 1024;

    @Test
    void 기준6_정기_메일과_인증_메일에_없음_목록이_없고_색은_6자리이며_102KB_미만이다() throws Exception {
        List<Mail> mails = dailyAndVerify();

        SoftAssertions soft = new SoftAssertions();
        for (Mail mail : mails) {
            String html = mail.html();
            String lower = html.toLowerCase(Locale.ROOT);
            for (String forbidden : FORBIDDEN) {
                soft.assertThat(lower)
                        .as("[기준6] %s에 %s가 없다", mail.name(), forbidden)
                        .doesNotContain(forbidden);
            }
            soft.assertThat(colorValues(html))
                    .as("[기준6] %s의 색 값", mail.name())
                    .isNotEmpty()
                    .allMatch(c -> c.length() == 7);
            soft.assertThat(lower).as("[기준6] %s에 rgb()·rgba()가 없다", mail.name()).doesNotContain("rgb(", "rgba(");
            soft.assertThat(html.getBytes(StandardCharsets.UTF_8).length)
                    .as("[기준6] %s HTML 크기", mail.name())
                    .isLessThan(MAX_BYTES);
        }
        soft.assertAll();
    }

    @Test
    void 기준6_색_검사는_3자리와_8자리를_잡는다() {
        assertThat(
                        colorValues(
                                "<table><tr><td style=\"color:#fff;background-color:#16181dcc;\" bgcolor=\"#ffffff\"></td></tr></table>"))
                .containsExactly("#fff", "#16181dcc", "#ffffff");
    }

    @Test
    void 기준7_메일의_모든_img는_기준_주소의_PNG이고_alt와_width_height가_있다() throws Exception {
        List<Mail> mails = dailyAndVerify();

        SoftAssertions soft = new SoftAssertions();
        for (Mail mail : mails) {
            Elements images = Jsoup.parse(mail.html()).select("img");
            soft.assertThat(images).as("[기준7] %s 그림", mail.name()).isNotEmpty();
            for (Element img : images) {
                String src = img.attr("src");
                soft.assertThat(src)
                        .as("[기준7] %s img src", mail.name())
                        .startsWith(PNG_PREFIX)
                        .endsWith(".png");
                soft.assertThat(img.attr("alt").isBlank())
                        .as("[기준7] %s %s alt", mail.name(), src)
                        .isFalse();
                soft.assertThat(img.attr("width"))
                        .as("[기준7] %s %s width", mail.name(), src)
                        .matches("[1-9][0-9]*");
                soft.assertThat(img.attr("height"))
                        .as("[기준7] %s %s height", mail.name(), src)
                        .matches("[1-9][0-9]*");
            }
        }
        soft.assertAll();
    }

    @Test
    void 기준7_정기_메일_그림은_로고와_졸린_땅굴_그림_인증_메일은_로고와_기본_땅굴_그림이다() throws Exception {
        data.activeSubscriber(SUBSCRIBER);
        runDay(TODAY, normalDay());
        Document daily = Jsoup.parse(dailyMailOn(TODAY).html());
        Document verify =
                Jsoup.parse(verificationMail("design-verify@example.com").html());

        Elements dailyImages = daily.select("img");
        Element logo = dailyImages.get(0);
        assertThat(logo.attr("src")).as("[기준7] 정기 메일 첫 그림 = 로고").isEqualTo(PNG_PREFIX + "logo-horizontal-2x.png");
        assertThat(logo.attr("alt")).isEqualTo("깃줍");
        assertThat(logo.attr("width")).isEqualTo("105");
        assertThat(logo.attr("height")).isEqualTo("40");
        Element sleepy = dailyImages.get(1);
        assertThat(sleepy.attr("src")).as("[기준7] 정기 메일 졸린 땅굴 그림").isEqualTo(PNG_PREFIX + "scene-mail-sleepy.png");
        assertThat(sleepy.attr("alt")).isEqualTo("좋은 아침이에요");
        assertThat(sleepy.attr("width")).isEqualTo("640");
        assertThat(sleepy.attr("height")).isEqualTo("196");
        assertThat(daily.select("img[src*=scene-mail-]")).as("[기준7] 땅굴 그림은 한 장").hasSize(1);
        assertThat(dailyImages.subList(2, dailyImages.size()))
                .as("[기준7] 머리 뒤 그림은 1위 응원 얼굴 40×40 하나")
                .singleElement()
                .satisfies(img -> {
                    assertThat(img.attr("src")).isEqualTo(PNG_PREFIX + "mole-09-cheering-80.png");
                    assertThat(img.attr("width")).isEqualTo("40");
                    assertThat(img.attr("height")).isEqualTo("40");
                });

        assertThat(verify.select("img"))
                .as("[기준7] 인증 메일 그림은 로고와 땅굴 그림")
                .satisfiesExactly(
                        img -> {
                            assertThat(img.attr("src")).isEqualTo(PNG_PREFIX + "logo-horizontal-2x.png");
                            assertThat(img.attr("alt")).isEqualTo("깃줍");
                            assertThat(img.attr("width")).isEqualTo("105");
                            assertThat(img.attr("height")).isEqualTo("40");
                        },
                        img -> {
                            assertThat(img.attr("src")).isEqualTo(PNG_PREFIX + "scene-mail-basic.png");
                            assertThat(img.attr("alt")).isEqualTo("반가워요");
                            assertThat(img.attr("width")).isEqualTo("640");
                            assertThat(img.attr("height")).isEqualTo("196");
                        });
    }

    @Test
    void 기준7_메일_그림_주소의_경로를_같은_앱에_GET하면_200_image_png다() throws Exception {
        List<Mail> mails = dailyAndVerify();

        SoftAssertions soft = new SoftAssertions();
        for (Mail mail : mails) {
            for (Element img : Jsoup.parse(mail.html()).select("img")) {
                String path = img.attr("src").substring(MailLinks.BASE_URL.length());
                Page file = open(path);
                soft.assertThat(file.status())
                        .as("[기준7] %s GET %s", mail.name(), path)
                        .isEqualTo(200);
                soft.assertThat(file.contentType())
                        .as("[기준7] %s %s 형식", mail.name(), path)
                        .isEqualTo("image/png");
            }
        }
        soft.assertAll();
    }

    @Test
    void 기준7_그림을_모두_지운_정기_메일에도_1위_hook_레포_이름_수신_거부_링크가_있다() {
        var subscriber = data.activeSubscriber(SUBSCRIBER);
        runDay(TODAY, normalDay());
        Document daily = Jsoup.parse(dailyMailOn(TODAY).html());

        daily.select("img").remove();

        assertThat(daily.select("img")).isEmpty();
        String text = daily.body().text();
        assertThat(text).as("[기준7] 1위 hook").contains(hookOf("owner1/repo1"));
        for (int rank = 1; rank <= 10; rank++) {
            assertThat(text).as("[기준7] %d위 레포 이름", rank).contains("owner" + rank + "/repo" + rank);
        }
        String unsubscribe = MailLinks.UNSUBSCRIBE_URL_PREFIX + subscriber.getUnsubscribeToken();
        assertThat(daily.select("a[href]"))
                .as("[기준7] 수신 거부 링크(머리말·꼬리말)")
                .filteredOn(a -> a.attr("href").equals(unsubscribe))
                .hasSize(2)
                .allSatisfy(a -> assertThat(a.text()).isNotBlank());
    }

    // ── 도우미 ──────────────────────────────────────────────────

    /**
     * FE-039 땅굴 (DEC-44, DESIGN.md §8): 정기 메일 본문 판은 테두리 없이 네 모서리 16px(머리 칸은 위, 꼬리말 칸은 아래), 순위 표시는 테두리 없는 알약. 버튼은 인증 메일에만 있어
     * (정기 메일에는 버튼이 없음, TE-014 기준5) 인증 메일의 버튼 칸으로 본다. {@code 다시 왔어요} 태그는 mail 모듈 {@code MailDesignTest}가 본다.
     */
    @Test
    void FE_039_메일_본문_판_순위_표시_버튼은_땅굴_값이다() throws Exception {
        List<Mail> mails = dailyAndVerify();
        Document daily = Jsoup.parse(mails.get(0).html());
        Element frame = daily.selectFirst("table[style*=border-radius:16px;]");
        assertThat(frame).as("정기 메일 본문 판").isNotNull();
        assertThat(frame.attr("style")).contains("background-color:#ffffff;").doesNotContain("border:");
        assertThat(frame.selectFirst("td").attr("bgcolor")).as("머리 칸").isEqualTo("#e3f1f4");
        Elements chips = daily.select("span:matchesOwn(^\\d+위$)");
        assertThat(chips).as("순위 표시").isNotEmpty();
        for (Element chip : chips) {
            assertThat(chip.attr("style"))
                    .as("%s 표시", chip.text())
                    .contains("border-radius:999px;")
                    .doesNotContain("border:");
        }

        Element button = Jsoup.parse(mails.get(1).html()).selectFirst("a:matchesOwn(^구독 확인하러 가기$)");
        assertThat(button).as("인증 메일 버튼").isNotNull();
        assertThat(button.attr("style")).contains("color:#fffdf9;");
        Element cell = button.parent();
        assertThat(cell.attr("bgcolor")).isEqualTo("#7a4a2e");
        assertThat(cell.attr("style")).contains("border-radius:12px;", "background-color:#7a4a2e;");
    }

    private record Mail(String name, String html) {}

    /** 정기 메일(직전 수집이 있는 날)과 인증 메일 한 통씩. */
    private List<Mail> dailyAndVerify() throws Exception {
        data.activeSubscriber(SUBSCRIBER);
        runDay(YESTERDAY, normalDay());
        runDay(TODAY, dayWithNewRepos(3));
        OutgoingMail daily = dailyMailOn(TODAY);
        OutgoingMail verify = verificationMail("design-verify@example.com");
        return List.of(new Mail("정기 메일", daily.html()), new Mail("인증 메일", verify.html()));
    }

    /** {@code style}·{@code bgcolor}·{@code color} 등에 쓴 {@code #…} 색 값. */
    private static List<String> colorValues(String html) {
        Document doc = Jsoup.parse(html);
        StringBuilder values = new StringBuilder();
        for (Element e : doc.getAllElements()) {
            e.attributes().forEach(a -> {
                String key = a.getKey().toLowerCase(Locale.ROOT);
                if (key.equals("style") || key.equals("bgcolor") || key.equals("color")) {
                    values.append(a.getValue()).append(' ');
                }
            });
        }
        Matcher m = HEX.matcher(values);
        return m.results().map(r -> "#" + r.group(1)).toList();
    }
}
