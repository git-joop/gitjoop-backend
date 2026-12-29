package com.gitjoop.acceptance.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import com.gitjoop.acceptance.design.DesignAcceptanceSupport;
import com.gitjoop.acceptance.support.MailLinks;
import java.time.Duration;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.assertj.core.api.SoftAssertions;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/**
 * TE-028: 구독 신청부터 수신 거부까지 화면의 폼·버튼과 메일의 링크만 따라간다 (F-001, F-002, F-003, F-008, F-030, DEC-33, DEC-44,
 * 04-ui-design.md §7.3·§7.4, DESIGN.md §11.8).
 *
 * <p>404·500의 상태 코드와 줍더지는 {@link PrivacyLinkAcceptanceTest}와 {@code design/CharacterAssetsAcceptanceTest}가 본다.
 */
@DisplayName("글이 짧은 화면: 구독 신청부터 수신 거부까지")
class ShortScreensAcceptanceTest extends DesignAcceptanceSupport {

    private static final LocalDate DAY = LocalDate.of(2026, 12, 1);
    private static final String READER = "short-screens@example.com";

    private static final String REFUSAL = "동의하지 않을 수 있지만, 그러면 구독할 수 없어요.";
    private static final String AGE = "만 14세 이상만 구독할 수 있어요.";

    private static final String LETTER_STAR = "scene-letter-star";
    private static final String LETTER = "scene-letter";
    private static final String STAR = "scene-star";
    private static final String CHEERING = "mole-09-cheering";

    @Test
    @DisplayName(
            "TE-028 기준3 (F-001~F-003): 구독 폼 → 메일의 인증 링크 → 구독 확인 버튼 → 완료. 링크를 열기만 해서는 구독되지 않고, 화면마다 제목·버튼·굴 안 그림이 정해져 있다")
    void subscribeByFollowingFormsAndLinks() throws Exception {
        Page w2 = open("/subscribe");
        assertScreen("W2", w2, "아침 8시에 새로운 저장소 주워다 드릴게요", LETTER_STAR, "구독하기 → post /subscribe");

        Page w3 = submitAndFollow(w2, "email", READER, "consent", "true");
        assertScreen("W3", w3, "메일함을 확인해 주세요", LETTER_STAR, "아카이브 둘러보기 → /archive");
        assertThat(status(READER)).containsExactly("PENDING");

        String link = linkIn(mailSender.sentTo(READER).getFirst().mail().text(), MailLinks.VERIFY_URL);
        open(link);
        Page w4a = open(link);
        assertScreen("W4a", w4a, "구독을 확인해 주세요", STAR, "구독 확인 → post /subscribe/verify");
        assertThat(status(READER)).as("인증 링크를 두 번 열기만 한 뒤").containsExactly("PENDING");

        Page w4 = submit(w4a);
        assertScreen("W4", w4, "구독이 완료됐어요", CHEERING, "지난 메일 먼저 보기 → /archive/dates");
        assertThat(status(READER)).as("구독 확인 버튼을 누른 뒤").containsExactly("ACTIVE");
    }

    @Test
    @DisplayName("TE-028 기준3 (F-003): 24시간이 지난 인증 링크는 만료 화면이고, 다시 신청하기를 누르면 구독 화면으로 간다")
    void expiredLinkLeadsBackToSubscribe() throws Exception {
        String link = linkIn(verificationMail(READER).text(), MailLinks.VERIFY_URL);
        clock.advance(Duration.ofHours(24).plusSeconds(1));

        Page w5 = open(link);

        assertScreen("W5", w5, "링크가 만료됐어요", LETTER, "다시 신청하기 → /subscribe");
        assertThat(status(READER)).as("만료된 링크를 연 뒤").containsExactly("PENDING");
        assertThat(open(w5.doc().select(".hill__actions a").attr("href")).view())
                .as("다시 신청하기")
                .isEqualTo("pages/subscribe");
    }

    @Test
    @DisplayName("TE-028 기준4 (F-008): 정기 메일의 수신 거부 링크 → 수신 거부 버튼 → 완료. 링크를 열거나 계속 받을래요를 눌러서는 처리되지 않는다")
    void unsubscribeByFollowingTheMailLink() throws Exception {
        data.activeSubscriber(SUBSCRIBER);
        runDay(DAY, normalDay());
        String link = linkIn(dailyMailOn(DAY).text(), MailLinks.UNSUBSCRIBE_URL);

        open(link);
        Page w6 = open(link);
        assertScreen("W6", w6, "메일을 그만 받으시겠어요?", LETTER, "수신 거부 → post /unsubscribe", "계속 받을래요 → /archive");
        assertThat(status(SUBSCRIBER)).as("링크를 두 번 열고 계속 받을래요까지 연 뒤").containsExactly("ACTIVE");

        Page w7 = submitAndFollow(w6);
        assertScreen("W7", w7, "수신 거부가 완료됐어요", STAR, "다시 구독하기 → /subscribe", "지난 메일 보기 → /archive/dates");
        assertThat(status(SUBSCRIBER)).as("수신 거부 버튼을 누른 뒤").isEmpty();
    }

    @Test
    @DisplayName("FE-063 (F-059): 꼬리말의 문의하기 → 문의 폼 → 보내기 → 보낸 뒤 화면. 고른 종류와 내용이 저장된다")
    void sendAnInquiryFromTheFooter() throws Exception {
        String link = open("/").doc().select("footer a:contains(문의하기)").attr("href");
        Page w14 = open(link);
        assertScreen("W14", w14, "고칠 점이나 의견이 있으면 알려 주세요", LETTER_STAR, "보내기 → post /contact");

        MvcResult sent = mvc.perform(post("/contact")
                        .param("kind", "opinion")
                        .param("content", "목록이 더 길면 좋겠어요.")
                        .param("website", ""))
                .andReturn();

        assertThat(sent.getResponse().getStatus()).isEqualTo(303);
        String location = sent.getResponse().getHeader("Location");
        assertThat(location).isEqualTo("/contact/sent");
        assertScreen("W15", open(location), "잘 받았어요", CHEERING, "아카이브 둘러보기 → /archive");
        assertThat(jdbc.queryForList("select kind || ' ' || content from inquiry", String.class))
                .containsExactly("OPINION 목록이 더 길면 좋겠어요.");
    }

    @Test
    @DisplayName(
            "TE-028 기준3 (F-001, F-030): 구독 폼의 동의 안내는 처리방침의 수집 항목·이용 목적(구독 줄)·보관 기간·만 14세 미만과 어긋나지 않고, 첫 화면의 두 폼과 오류 화면에도 있다")
    void consentSummaryAgreesWithThePrivacyPolicy() throws Exception {
        List<String> summary =
                open("/subscribe").doc().select(".field__summary li").eachText();
        Document privacy = open("/privacy").doc();

        assertThat(summary).as("동의 안내 줄 수").hasSize(5);
        assertThat(summary.subList(0, 3))
                .extracting(line -> line.substring(0, line.indexOf(':')))
                .as("요약 세 줄의 이름")
                .containsExactly("수집 항목", "이용 목적", "보관 기간");
        List<String> items = values(summary.get(0));
        assertThat(items).as("요약의 수집 항목 수").hasSize(3);
        List<String> policyItems =
                Arrays.asList(subscribeLine(privacy, "수집 항목", 4).split(", "));
        assertThat(policyItems).as("처리방침의 구독할 때 항목 수 = 요약의 앞 두 항목").hasSize(2);
        for (int i = 0; i < policyItems.size(); i++) {
            assertThat(policyItems.get(i)).as("수집 항목 %d", i + 1).endsWith(items.get(i));
        }
        assertThat(policyLines(privacy, "수집 항목").get(1))
                .as("수집 항목 3: 처리방침 둘째 줄의 이름")
                .startsWith("구독하는 동안 생기는 " + items.get(2) + ": ");
        assertThat(subscribeLine(privacy, "이용 목적", 3).replaceAll("\\(.*?\\)", ""))
                .as("이용 목적(메일 종류를 적은 괄호를 뺌)")
                .endsWith(values(summary.get(1)).getFirst());
        assertThat(policy(privacy, "보관 기간"))
                .as("보관 기간")
                .contains(values(summary.get(2)).getFirst().split("[()]"));
        assertThat(summary.subList(3, 5)).containsExactly(REFUSAL, AGE);
        assertThat(policy(privacy, "만 14세 미만")).as("만 14세 미만").isEqualTo("만 14세 미만은 구독할 수 없어요.");

        assertThat(perform(post("/subscribe").param("email", "not-an-email")))
                .as("오류 화면")
                .satisfies(error -> {
                    assertThat(error.status()).isEqualTo(400);
                    assertThat(error.doc().select(".field__summary li").eachText())
                            .isEqualTo(summary);
                });

        List<String> notices = open("/")
                .doc()
                .select("main form[action=/subscribe] .field__notice")
                .eachText();
        assertThat(notices).as("첫 화면(최근 메일 없음)의 두 폼").hasSize(2);
        for (String notice : notices) {
            assertThat(notice).contains(items).contains(values(summary.get(1)).getFirst(), "구독하는 동안", REFUSAL, AGE);
        }
    }

    // ── 도우미 ──────────────────────────────────────────────────

    /** 제목, 굴 안 그림 하나, 버튼·링크(글자 → 갈 곳). 링크는 모두 열어 200인지 본다. */
    private void assertScreen(String name, Page page, String title, String inside, String... actions) throws Exception {
        SoftAssertions soft = new SoftAssertions();
        soft.assertThat(page.status()).as("%s 상태", name).isEqualTo(200);
        soft.assertThat(page.doc().select("main h1").eachText())
                .as("%s 제목", name)
                .containsExactly(title);
        soft.assertThat(page.doc().select(".scene--hill > img").eachAttr("src"))
                .as("%s 굴 안 그림", name)
                .containsExactly("/brand/svg/" + inside + ".svg");
        soft.assertThat(page.doc().select("main button[type=submit], main .hill__actions a").stream()
                        .map(ShortScreensAcceptanceTest::action)
                        .toList())
                .as("%s 버튼·링크", name)
                .containsExactly(actions);
        for (String href : page.doc().select("main .hill__actions a").eachAttr("href")) {
            soft.assertThat(open(href).status()).as("%s의 %s", name, href).isEqualTo(200);
        }
        soft.assertAll();
    }

    private static String action(Element e) {
        Element form = e.closest("form");
        return e.text() + " → " + (form == null ? e.attr("href") : form.attr("method") + " " + form.attr("action"));
    }

    /** 화면의 폼 하나를 숨은 칸 값 그대로, {@code inputs}(이름, 값 순서)를 채워 보낸다. */
    private Page submit(Page page, String... inputs) throws Exception {
        return perform(formRequest(page, inputs));
    }

    private Page submitAndFollow(Page page, String... inputs) throws Exception {
        MvcResult result = mvc.perform(formRequest(page, inputs)).andReturn();
        assertThat(result.getResponse().getStatus()).as("폼을 보낸 응답").isEqualTo(303);
        String location = result.getResponse().getHeader("Location");
        assertThat(location).as("이동 주소").isNotNull();
        return open(location);
    }

    private static MockHttpServletRequestBuilder formRequest(Page page, String... inputs) {
        Element form = page.doc().selectFirst("main form");
        assertThat(form).as("화면의 폼").isNotNull();
        MockHttpServletRequestBuilder request = post(form.attr("action"));
        form.select("input[type=hidden]").forEach(hidden -> request.param(hidden.attr("name"), hidden.attr("value")));
        for (int i = 0; i < inputs.length; i += 2) {
            assertThat(form.select("input[name=" + inputs[i] + "]"))
                    .as("폼의 %s 칸", inputs[i])
                    .hasSize(1);
            request.param(inputs[i], inputs[i + 1]);
        }
        return request;
    }

    /** 메일 글에 있는 링크의 공개 주소 뒤(경로와 토큰). */
    private static String linkIn(String mailText, Pattern url) {
        Matcher m = url.matcher(mailText);
        assertThat(m.find()).as("메일의 링크 %s", url).isTrue();
        return m.group().substring(MailLinks.BASE_URL.length());
    }

    private List<String> status(String email) {
        return jdbc.queryForList("select status from subscriber where email = ?", String.class, email);
    }

    /** {@code 이름: 값, 값}의 값들. */
    private static List<String> values(String summaryLine) {
        return Arrays.asList(
                summaryLine.substring(summaryLine.indexOf(": ") + 2).split(", "));
    }

    /** 첫 줄이 구독, 마지막 줄이 문의인 항목의 첫 줄(구독). */
    private static String subscribeLine(Document privacy, String title, int lineCount) {
        List<String> lines = policyLines(privacy, title);
        assertThat(lines).as("처리방침의 %s 줄", title).hasSize(lineCount);
        assertThat(lines.getFirst()).as("%s 첫 줄", title).matches("구독(할 때)?: .+");
        assertThat(lines.getLast()).as("%s 마지막 줄", title).startsWith("문의");
        return lines.getFirst().replaceFirst("^구독(할 때)?: ", "");
    }

    private static List<String> policyLines(Document privacy, String title) {
        return policyItem(privacy, title).select(".policy-item__body li").eachText();
    }

    private static String policy(Document privacy, String title) {
        return policyItem(privacy, title).select(".policy-item__body").text();
    }

    private static Element policyItem(Document privacy, String title) {
        List<Element> items = privacy.select(".policy-item").stream()
                .filter(item -> item.select("h2").text().equals(title))
                .toList();
        assertThat(items).as("처리방침의 %s", title).hasSize(1);
        return items.getFirst();
    }
}
