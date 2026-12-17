package com.gitjoop.acceptance.mail;

import static com.gitjoop.acceptance.support.MultiDayRunner.list;
import static com.gitjoop.acceptance.support.MultiDayRunner.names;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

import com.gitjoop.acceptance.design.DesignAcceptanceSupport;
import com.gitjoop.acceptance.support.MailLinks;
import com.gitjoop.acceptance.support.MultiDayRunner;
import com.gitjoop.mail.send.OutgoingMail;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import javax.imageio.ImageIO;
import org.assertj.core.api.SoftAssertions;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.jsoup.select.Elements;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletResponse;

/**
 * TE-027 땅굴 메일 인수 테스트 (F-006, F-008, F-042, F-043, DEC-33, DEC-44, DESIGN.md §8·§8.1, 04-ui-design.md §4).
 *
 * <p>실제 하루 배치를 사흘 돌려 받은 정기 메일(새로 들어온 레포가 1위인 날, 계속 있는 레포가 1위인 날, 새로 들어온 레포가 0개인 날)과, 구독 신청 →
 * 인증 메일 → 확인으로 받은 인증·환영 메일을 본다. 이미 다른 테스트가 보는 것은 여기서 다시 보지 않는다:
 *
 * <ul>
 *   <li>로고·땅굴 그림의 주소·대체 글, 그림 주소 응답: {@code design/CharacterAssetsAcceptanceTest}, {@code design/MailDesignAcceptanceTest}</li>
 *   <li>응원 얼굴·빈손 그림: {@code design/EntryFaceAcceptanceTest}</li>
 *   <li>수신 거부 링크: {@code mail/DailyMailContentAcceptanceTest}, {@code unsubscribe/UnsubscribePageAcceptanceTest},
 *       {@code welcome/WelcomeUnsubscribeAcceptanceTest}</li>
 *   <li>"없음" 목록·102KB: {@code design/MailDesignAcceptanceTest}, {@code welcome/WelcomeMailShapeAcceptanceTest}</li>
 * </ul>
 */
@DisplayName("F-043 땅굴 메일")
class BurrowMailAcceptanceTest extends DesignAcceptanceSupport {

    private static final LocalDate NEW_FIRST = LocalDate.of(2026, 12, 1);
    private static final LocalDate STAY_FIRST = LocalDate.of(2026, 12, 2);
    private static final LocalDate NO_NEW = LocalDate.of(2026, 12, 3);

    private static final String READER = "burrow-reader@example.com";

    /** 첫날 탑10: 모두 새로 들어온 레포. */
    private static final List<String> FIRST_TOP = names("keep", "k", 10);

    private static final List<String> FRESH = List.of("fresh/two", "fresh/five");

    /** 둘째·셋째 날 탑10: 1위는 계속 있는 레포, 둘째 날 2위·5위만 새로 들어온 레포. */
    private static final List<String> SECOND_TOP = secondTop();

    private static final String UNSUBSCRIBE = "수신 거부";
    private static final String PAST_MAILS = "지난 메일 모아 보기";

    @Test
    @DisplayName("TE-027 (F-043, DEC-44): 세 종류 메일의 땅굴 그림 주소를 앱에 요청하면 200과 1280×392 PNG가 온다")
    void sceneImagesAreServedAtDoubleSize() throws Exception {
        data.activeSubscriber(SUBSCRIBER);
        runDay(NEW_FIRST, list(FIRST_TOP));
        Map<String, OutgoingMail> mails = new LinkedHashMap<>();
        mails.put("정기 메일", dailyMailOn(NEW_FIRST));
        mails.put("환영 메일", subscribeAndReceiveWelcome(READER));
        mails.put("인증 메일", verificationMail("burrow-verify@example.com"));

        SoftAssertions soft = new SoftAssertions();
        for (Map.Entry<String, OutgoingMail> mail : mails.entrySet()) {
            Elements scenes = Jsoup.parse(mail.getValue().html()).select("img[src*=/scene-mail-]");
            assertThat(scenes).as("%s 땅굴 그림", mail.getKey()).hasSize(1);
            String src = scenes.getFirst().attr("src");
            assertThat(src).as("%s 땅굴 그림 주소", mail.getKey()).startsWith(MailLinks.BASE_URL + "/");
            MockHttpServletResponse file =
                    mvc.perform(get(pathOf(src))).andReturn().getResponse();
            soft.assertThat(file.getStatus())
                    .as("%s GET %s", mail.getKey(), src)
                    .isEqualTo(200);
            soft.assertThat(file.getContentType())
                    .as("%s %s 형식", mail.getKey(), src)
                    .isEqualTo("image/png");
            soft.assertThat(sizeOf(file.getContentAsByteArray()))
                    .as("%s %s 실제 크기", mail.getKey(), src)
                    .isEqualTo("1280×392");
        }
        soft.assertAll();
    }

    @Test
    @DisplayName("TE-027 (F-043, DEC-33): 그림을 모두 지운 정기 메일 3종에도 날짜·제목·순위·레포 이름·내용·수신 거부가 글자로 있다")
    void dailyMailsReadWithoutImages() {
        runThreeDays();

        SoftAssertions soft = new SoftAssertions();

        Document newFirst = withoutImages(dailyMailOn(NEW_FIRST));
        assertHead(soft, "새로 들어온 레포가 1위인 날", newFirst, "12월 1일 (화)", "오늘 주운 레포 10개");
        assertRanked(soft, "새로 들어온 레포가 1위인 날", newFirst, FIRST_TOP);
        for (String repo : FIRST_TOP) {
            soft.assertThat(itemOf(newFirst, repo))
                    .as("새로 들어온 레포가 1위인 날 %s 내용", repo)
                    .contains(hookOf(repo), "한 줄 소개");
        }
        assertFooter(soft, "새로 들어온 레포가 1위인 날", newFirst);

        Document stayFirst = withoutImages(dailyMailOn(STAY_FIRST));
        assertHead(soft, "계속 있는 레포가 1위인 날", stayFirst, "12월 2일 (수)", "오늘 주운 레포 2개");
        assertRanked(soft, "계속 있는 레포가 1위인 날", stayFirst, SECOND_TOP);
        for (String repo : SECOND_TOP) {
            soft.assertThat(itemOf(stayFirst, repo))
                    .as("계속 있는 레포가 1위인 날 %s 내용", repo)
                    .contains(FRESH.contains(repo) ? hookOf(repo) : "2일째 · 순위 그대로");
        }
        assertFooter(soft, "계속 있는 레포가 1위인 날", stayFirst);

        Document noNew = withoutImages(dailyMailOn(NO_NEW));
        assertHead(soft, "새로 들어온 레포가 0개인 날", noNew, "12월 3일 (목)", "오늘은 새 레포가 없어요");
        soft.assertThat(noNew.body().text())
                .as("새로 들어온 레포가 0개인 날 안내")
                .contains("오늘은 탑10에 새로 들어온 레포가 없어요", "탑10이 어제와 비슷해요. 계속 있는 레포만 아래에 모았어요.");
        assertRanked(soft, "새로 들어온 레포가 0개인 날", noNew, SECOND_TOP);
        for (String repo : SECOND_TOP) {
            soft.assertThat(itemOf(noNew, repo))
                    .as("새로 들어온 레포가 0개인 날 %s 내용", repo)
                    .contains(FRESH.contains(repo) ? "2일째 · 순위 그대로" : "3일째 · 순위 그대로");
        }
        assertFooter(soft, "새로 들어온 레포가 0개인 날", noNew);
        soft.assertAll();
    }

    @Test
    @DisplayName("TE-027 (F-042, F-043): 그림을 모두 지운 인증·환영 메일에도 제목·안내·레포·링크가 글자로 있다")
    void verifyAndWelcomeMailsReadWithoutImages() throws Exception {
        data.activeSubscriber(SUBSCRIBER);
        runDay(NEW_FIRST, list(FIRST_TOP));
        Document welcome = withoutImages(subscribeAndReceiveWelcome(READER));
        Document verify = withoutImages(verificationMail("burrow-verify@example.com"));

        SoftAssertions soft = new SoftAssertions();
        soft.assertThat(headOf(welcome, "구독을 환영해요")).as("환영 메일 머리").contains(UNSUBSCRIBE);
        soft.assertThat(welcome.body().text()).as("환영 메일 안내").contains("구독해 주셔서 고마워요.", "아래는 12월 1일 (화) 메일이에요.");
        assertRanked(soft, "환영 메일", welcome, FIRST_TOP);
        for (String repo : FIRST_TOP) {
            soft.assertThat(itemOf(welcome, repo)).as("환영 메일 %s 내용", repo).contains(hookOf(repo), "한 줄 소개");
        }
        assertFooter(soft, "환영 메일", welcome);

        soft.assertThat(headOf(verify, "구독 인증을 완료해 주세요"))
                .as("인증 메일 머리에는 수신 거부가 없다")
                .doesNotContain(UNSUBSCRIBE);
        soft.assertThat(verify.select("a[href^=" + MailLinks.VERIFY_URL_PREFIX + "]")
                        .eachText())
                .as("인증 메일의 인증 링크 글자")
                .hasSize(2)
                .first()
                .isEqualTo("구독 확인하러 가기");
        soft.assertThat(verify.body().text()).as("인증 메일 꼬리말").contains("링크는 24시간 동안만 쓸 수 있어요.");
        soft.assertAll();
    }

    @Test
    @DisplayName("TE-027 (F-006, F-042): 정기·환영 메일의 '지난 메일 모아 보기'를 열면 /archive/dates의 날짜별 소개 목록이다")
    void pastMailsLinkOpensDateList() throws Exception {
        data.activeSubscriber(SUBSCRIBER);
        runDay(NEW_FIRST, list(FIRST_TOP));
        Map<String, OutgoingMail> mails = new LinkedHashMap<>();
        mails.put("정기 메일", dailyMailOn(NEW_FIRST));
        mails.put("환영 메일", subscribeAndReceiveWelcome(READER));

        for (Map.Entry<String, OutgoingMail> mail : mails.entrySet()) {
            List<String> hrefs = Jsoup.parse(mail.getValue().html())
                    .select("a:matchesOwn(^" + PAST_MAILS + "$)")
                    .eachAttr("href");
            assertThat(hrefs)
                    .as("%s '%s' 주소", mail.getKey(), PAST_MAILS)
                    .containsExactly(MailLinks.BASE_URL + "/archive/dates");
            Page opened = open(pathOf(hrefs.getFirst()));
            assertThat(opened.status())
                    .as("%s '%s' 열기", mail.getKey(), PAST_MAILS)
                    .isEqualTo(200);
            assertThat(opened.view()).as("%s에서 연 화면", mail.getKey()).isEqualTo("pages/archive-list");
            assertThat(opened.doc().select("main a[href=/archive/" + NEW_FIRST + "]"))
                    .as("%s에서 연 날짜별 소개 목록의 그날 링크", mail.getKey())
                    .isNotEmpty();
        }
    }

    @Test
    @DisplayName("TE-027 (F-042): 환영 메일의 레포 부분은 세 날 모두 그날 정기 메일과 HTML·텍스트가 똑같다")
    void welcomeRepoPartEqualsThatDaysDailyMail() throws Exception {
        data.activeSubscriber(SUBSCRIBER);
        Map<LocalDate, List<String>> days = new LinkedHashMap<>();
        days.put(NEW_FIRST, FIRST_TOP);
        days.put(STAY_FIRST, SECOND_TOP);
        days.put(NO_NEW, SECOND_TOP);

        for (Map.Entry<LocalDate, List<String>> day : days.entrySet()) {
            LocalDate date = day.getKey();
            runDay(date, list(day.getValue()));
            OutgoingMail daily = dailyMailOn(date);
            OutgoingMail welcome = subscribeAndReceiveWelcome("burrow-" + date + "@example.com");

            String dailyPart = repoPart(daily, day.getValue());
            assertThat(repoPart(welcome, day.getValue()))
                    .as("%s 환영 메일 HTML의 레포 부분", date)
                    .isEqualTo(dailyPart);
            assertThat(textRepoPart(daily)).as("%s 정기 메일 텍스트의 레포 부분", date).contains(day.getValue());
            assertThat(textRepoPart(welcome)).as("%s 환영 메일 텍스트의 레포 부분", date).isEqualTo(textRepoPart(daily));
        }
    }

    // ── 도우미 ──────────────────────────────────────────────────

    private static List<String> secondTop() {
        List<String> top = new ArrayList<>(FIRST_TOP);
        top.set(1, FRESH.get(0));
        top.set(4, FRESH.get(1));
        return List.copyOf(top);
    }

    private void runThreeDays() {
        data.activeSubscriber(SUBSCRIBER);
        runDay(NEW_FIRST, list(FIRST_TOP));
        runDay(STAY_FIRST, list(SECOND_TOP));
        runDay(NO_NEW, list(SECOND_TOP));
    }

    private OutgoingMail subscribeAndReceiveWelcome(String email) throws Exception {
        assertThat(subscribeAndVerify(email).status()).as("%s 구독 확인", email).isEqualTo(200);
        return welcomeMail(email);
    }

    private static String pathOf(String url) {
        return url.substring(MailLinks.BASE_URL.length());
    }

    private static String sizeOf(byte[] png) throws Exception {
        BufferedImage image = ImageIO.read(new ByteArrayInputStream(png));
        return image == null ? "그림이 아님" : image.getWidth() + "×" + image.getHeight();
    }

    private static Document withoutImages(OutgoingMail mail) {
        Document doc = Jsoup.parse(mail.html());
        doc.select("img").remove();
        return doc;
    }

    /** 제목 문단이 든 머리 칸의 글자. */
    private static String headOf(Document doc, String title) {
        Element heading = doc.selectFirst("p:matchesOwn(^" + title + "$)");
        assertThat(heading).as("머리의 제목 '%s'", title).isNotNull();
        Element head = heading.closest("td[bgcolor]");
        assertThat(head).as("제목 '%s'가 든 머리 칸", title).isNotNull();
        return head.text();
    }

    private static void assertHead(SoftAssertions soft, String mail, Document doc, String date, String title) {
        soft.assertThat(headOf(doc, title)).as("%s 머리", mail).contains(UNSUBSCRIBE, date, title);
    }

    private static void assertFooter(SoftAssertions soft, String mail, Document doc) {
        soft.assertThat(doc.select("a[href^=" + MailLinks.UNSUBSCRIBE_URL_PREFIX + "]")
                        .eachText())
                .as("%s 머리·꼬리말의 수신 거부 글자", mail)
                .containsExactly(UNSUBSCRIBE, UNSUBSCRIBE);
    }

    /** 탑10의 레포마다 항목이 하나이고 그 항목이 {@code n위}로 시작한다. */
    private static void assertRanked(SoftAssertions soft, String mail, Document doc, List<String> top) {
        for (int i = 0; i < top.size(); i++) {
            soft.assertThat(itemOf(doc, top.get(i)))
                    .as("%s %s 항목", mail, top.get(i))
                    .startsWith((i + 1) + "위 ")
                    .contains(top.get(i));
        }
    }

    /** 이름 링크가 든 항목 칸의 글자. */
    private static String itemOf(Document doc, String repo) {
        Elements links = doc.select("a:matchesOwn(^" + repo + "$)");
        assertThat(links).as("%s 이름 링크", repo).hasSize(1);
        Element item = links.getFirst().closest("td");
        assertThat(item).as("%s 항목 칸", repo).isNotNull();
        return item.text();
    }

    /** 메일 HTML의 레포 부분: 탑10 이름 링크를 모두 품은 가장 안쪽 표. */
    private static String repoPart(OutgoingMail mail, List<String> top) {
        Document doc = Jsoup.parse(mail.html());
        Element first = doc.selectFirst("a:matchesOwn(^" + top.getFirst() + "$)");
        assertThat(first).as("%s 이름 링크", top.getFirst()).isNotNull();
        return first.parents().stream()
                .filter(e -> e.tagName().equals("table"))
                .filter(e -> e.select("a").eachText().containsAll(top))
                .findFirst()
                .orElseThrow()
                .outerHtml();
    }

    private static String textRepoPart(OutgoingMail mail) {
        return MultiDayRunner.newSection(mail.text()) + MultiDayRunner.staySection(mail.text());
    }
}
