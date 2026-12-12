package com.gitjoop.acceptance.welcome;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import com.gitjoop.acceptance.support.MailLinks;
import com.gitjoop.acceptance.support.RecordingMailSender.SentMail;
import java.time.LocalDate;
import java.util.List;
import java.util.regex.Matcher;
import org.jsoup.Jsoup;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;

/**
 * TE-015 ⑥ 원클릭 수신 거부(F-009)와 ⑧ 반송(F-028). 환영 메일의 수신 거부 링크·헤더는 정기 메일과 같은 모양이다
 * (02-architecture.md §5.1). 환영 메일은 발송 행이 없으므로 반송 웹훅은 받는 주소로 구독자를 찾는다(§4.4 "발송 기록").
 */
@DisplayName("F-009·F-028 환영 메일의 수신 거부와 반송")
class WelcomeUnsubscribeAcceptanceTest extends WelcomeAcceptanceSupport {

    private static final LocalDate LATEST = LocalDate.of(2026, 11, 24);
    private static final String OTHER = "other@example.com";

    @Test
    @DisplayName("TE-015 ⑥원클릭(F-009): 환영 메일의 List-Unsubscribe 주소로 POST하면 확인 화면 없이 200이고 구독자가 지워진다")
    void oneClickFromWelcomeMailDeletesSubscriber() throws Exception {
        publishDay(LATEST, "latest");
        SentMail welcome = subscribeAndReceiveWelcome(READER);
        data.activeSubscriber(OTHER);

        assertThat(welcome.mail().headers()).containsEntry("List-Unsubscribe-Post", "List-Unsubscribe=One-Click");
        String header = welcome.mail().headers().get("List-Unsubscribe");
        assertThat(header).as("List-Unsubscribe 헤더").isNotNull();
        Matcher m = MailLinks.ONE_CLICK_HEADER.matcher(header);
        assertThat(m.matches())
                .as("<%s…> 형식: %s", MailLinks.ONE_CLICK_URL_PREFIX, header)
                .isTrue();
        String token = m.group(1);
        assertThat(subscriber(READER)).containsEntry("unsubscribe_token", token);

        MvcResult result = mvc.perform(post("/unsubscribe/one-click?token={token}", token)
                        .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                        .content("List-Unsubscribe=One-Click"))
                .andReturn();

        assertThat(result.getResponse().getStatus()).isEqualTo(200);
        assertThat(result.getResponse().getContentAsString()).as("확인 화면 없음").isEmpty();
        assertThat(result.getResponse().getHeader("Location"))
                .as("다른 화면으로 보내지 않음")
                .isNull();
        assertThat(subscriber(READER)).as("구독자가 지워진다").isNull();
        assertThat(subscriber(OTHER)).as("다른 구독자는 그대로").isNotNull();
    }

    @Test
    @DisplayName("TE-015 ⑥원클릭(F-009): 환영 메일 머리말·꼬리말의 수신 거부 링크는 W6(수신 거부 확인 화면)을 연다")
    void headerAndFooterLinksOpenUnsubscribePage() throws Exception {
        publishDay(LATEST, "latest");
        SentMail welcome = subscribeAndReceiveWelcome(READER);
        String token = (String) subscriber(READER).get("unsubscribe_token");
        String link = MailLinks.UNSUBSCRIBE_URL_PREFIX + token;

        List<String> hrefs = Jsoup.parse(welcome.mail().html())
                .select("a[href^=" + MailLinks.UNSUBSCRIBE_URL_PREFIX + "]")
                .eachAttr("href");
        assertThat(hrefs).as("머리말과 꼬리말 두 곳").containsExactly(link, link);
        assertThat(welcome.mail().text()).contains(link);

        MvcResult opened =
                mvc.perform(get("/unsubscribe").param("token", token)).andReturn();

        assertThat(opened.getResponse().getStatus()).isEqualTo(200);
        assertThat(viewName(opened)).as("W6").isEqualTo("pages/unsubscribe");
        assertThat(subscriber(READER)).as("링크를 열기만 해서는 지워지지 않는다").isNotNull();
    }

    @Test
    @DisplayName("TE-015 ⑧반송(F-028): 환영 메일 주소로 영구 반송 웹훅(발송 행 없음, data.to = 그 주소)이 오면 구독자가 지워진다")
    void permanentBounceOfWelcomeMailDeletesSubscriber() throws Exception {
        publishDay(LATEST, "latest");
        SentMail welcome = subscribeAndReceiveWelcome(READER);
        data.activeSubscriber(OTHER);
        assertThat(deliveryCount()).as("환영 메일은 발송 행이 없다").isZero();

        MvcResult result = webhook(permanentBounce(welcome));

        assertThat(result.getResponse().getStatus()).as("서명한 웹훅 응답").isEqualTo(200);
        assertThat(subscriber(READER)).as("구독자가 지워진다").isNull();
        assertThat(subscriber(OTHER)).as("다른 구독자는 그대로").isNotNull();
    }
}
