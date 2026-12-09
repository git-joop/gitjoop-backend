package com.gitjoop.acceptance.unsubscribe;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import com.gitjoop.core.subscription.Subscriber;
import java.time.Duration;
import java.time.LocalDate;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MvcResult;

/**
 * F-008 수신 거부: 메일의 수신 거부 링크를 누르면 수신 거부 페이지가 열린다. 버튼을 누르면 이메일 주소가 삭제되고,
 * 다음 발송부터 메일이 가지 않는다. 링크를 열기만 해서는(GET) 해지되지 않는다 (planning/02 §3, TE-003).
 *
 * <p>링크는 실제로 발송한 정기 메일 본문에서 꺼낸다. 화면 경로는 02-architecture.md §6.2(W6·W7).
 */
@DisplayName("F-008 수신 거부")
class UnsubscribePageAcceptanceTest extends UnsubscribeAcceptanceSupport {

    private static final LocalDate DAY1 = LocalDate.of(2026, 11, 25);
    private static final LocalDate DAY2 = LocalDate.of(2026, 11, 26);

    @Test
    @DisplayName("F-008: 메일의 수신 거부 링크를 열면(GET) 버튼이 있는 수신 거부 페이지가 열리고, 여러 번 열어도 삭제되지 않는다")
    void openingLinkShowsPageAndDoesNotDelete() throws Exception {
        data.activeSubscriber("reader@example.com");
        sendDailyMail(DAY1);
        String token = unsubscribeTokenOf(onlyDailyMail("reader@example.com"));

        MvcResult first = mvc.perform(get("/unsubscribe").param("token", token)).andReturn();
        // 메일 보안 프로그램이 링크를 미리 여는 경우
        MvcResult second =
                mvc.perform(get("/unsubscribe").param("token", token)).andReturn();

        for (MvcResult opened : new MvcResult[] {first, second}) {
            assertThat(opened.getResponse().getStatus()).isEqualTo(200);
            assertThat(viewName(opened)).isEqualTo("pages/unsubscribe");
            String html = opened.getResponse().getContentAsString();
            assertThat(html)
                    .as("버튼(POST /unsubscribe) 폼")
                    .contains("method=\"post\"")
                    .contains("action=\"/unsubscribe\"")
                    .contains("value=\"" + token + "\"")
                    .contains("수신 거부</button>");
        }
        assertThat(exists("reader@example.com")).as("링크를 열기만 해서는 해지되지 않는다").isTrue();
    }

    @Test
    @DisplayName("F-008: 수신 거부 페이지의 버튼(POST)을 누르면 주소가 삭제되고 완료 화면으로 간다")
    void buttonDeletesSubscriber() throws Exception {
        data.activeSubscriber("reader@example.com");
        data.activeSubscriber("other@example.com");
        sendDailyMail(DAY1);
        String token = unsubscribeTokenOf(onlyDailyMail("reader@example.com"));

        MvcResult pressed =
                mvc.perform(post("/unsubscribe").param("token", token)).andReturn();

        assertThat(pressed.getResponse().getStatus()).isEqualTo(303);
        assertThat(pressed.getResponse().getHeader("Location")).isEqualTo("/unsubscribe/done");
        assertThat(exists("reader@example.com")).as("수신 거부한 주소는 삭제된다").isFalse();
        assertThat(exists("other@example.com")).as("다른 구독자는 그대로").isTrue();
        assertThat(jdbc.queryForObject(
                        "select count(*) from subscriber where email = ?", Integer.class, "reader@example.com"))
                .isZero();

        MvcResult done = mvc.perform(get("/unsubscribe/done")).andReturn();
        assertThat(done.getResponse().getStatus()).isEqualTo(200);
        assertThat(viewName(done)).isEqualTo("pages/unsubscribe-done");

        // 같은 링크를 다시 열면 확인 페이지가 아니라 완료 화면(W7)이고, 아무것도 바뀌지 않는다
        MvcResult reopened =
                mvc.perform(get("/unsubscribe").param("token", token)).andReturn();
        assertThat(reopened.getResponse().getStatus()).isEqualTo(200);
        assertThat(viewName(reopened)).isEqualTo("pages/unsubscribe-done");
        assertThat(subscriberCount()).isEqualTo(1);
    }

    @Test
    @DisplayName("F-008: 수신 거부하면 다음 발송부터 메일이 가지 않는다")
    void noMailFromNextSend() throws Exception {
        data.activeSubscriber("reader@example.com");
        data.activeSubscriber("other@example.com");
        sendDailyMail(DAY1);
        String token = unsubscribeTokenOf(onlyDailyMail("reader@example.com"));
        mvc.perform(post("/unsubscribe").param("token", token)).andReturn();

        sendDailyMail(DAY2);

        assertThat(dailyMails("reader@example.com")).as("수신 거부한 주소: 첫날 1통뿐").hasSize(1);
        assertThat(dailyMails("other@example.com")).as("다른 구독자: 이틀 모두 받음").hasSize(2);
        assertThat(jdbc.queryForObject("""
                select count(*) from delivery d join daily_run r on r.id = d.run_id
                where r.run_date = ? and d.recipient_kind = 'SUBSCRIBER'""", Integer.class, DAY2))
                .as("다음 날 발송 행은 남은 구독자 1명뿐")
                .isEqualTo(1);
    }

    @Test
    @DisplayName("F-008: 인증 대기 중인 신청도 수신 거부 토큰이 맞으면 페이지가 열리고 버튼으로 삭제된다 (02-architecture §4.4)")
    void pendingSubscriberCanUnsubscribe() throws Exception {
        Subscriber pending = data.pendingSubscriber("pending@example.com", "unused-hash", Duration.ofHours(24));
        String token = pending.getUnsubscribeToken();

        MvcResult opened =
                mvc.perform(get("/unsubscribe").param("token", token)).andReturn();
        assertThat(viewName(opened)).isEqualTo("pages/unsubscribe");
        assertThat(exists("pending@example.com")).isTrue();

        mvc.perform(post("/unsubscribe").param("token", token)).andReturn();
        assertThat(exists("pending@example.com")).isFalse();
    }

    @Test
    @DisplayName("F-008: 모르는 토큰으로 열면 완료 화면이고, 버튼(POST)도 같은 303이며 아무도 삭제되지 않는다")
    void unknownTokenDeletesNothing() throws Exception {
        data.activeSubscriber("reader@example.com");

        MvcResult opened =
                mvc.perform(get("/unsubscribe").param("token", "unknown-token")).andReturn();
        MvcResult pressed = mvc.perform(post("/unsubscribe").param("token", "unknown-token"))
                .andReturn();

        assertThat(opened.getResponse().getStatus()).isEqualTo(200);
        assertThat(viewName(opened)).isEqualTo("pages/unsubscribe-done");
        assertThat(pressed.getResponse().getStatus()).isEqualTo(303);
        assertThat(pressed.getResponse().getHeader("Location")).isEqualTo("/unsubscribe/done");
        assertThat(exists("reader@example.com")).isTrue();
    }
}
