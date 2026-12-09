package com.gitjoop.acceptance.subscription;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MvcResult;

/** 다시 구독 인수 테스트 (TE-002, F-010): 수신 거부한 주소도 F-001~F-003과 같은 과정으로 다시 구독된다. */
class ResubscribeAcceptanceTest extends SubscriptionAcceptanceSupport {

    private static final String EMAIL = "reader@example.test";

    @Test
    void F010_수신_거부한_주소로_다시_신청하면_같은_과정으로_다시_구독된다() throws Exception {
        subscribeAndActivate(EMAIL);
        String unsubscribeToken = (String) subscriber(EMAIL).get("unsubscribe_token");
        MvcResult unsubscribed = perform(post("/unsubscribe").param("token", unsubscribeToken));
        assertThat(unsubscribed.getResponse().getStatus()).isEqualTo(303);
        assertThat(subscriber(EMAIL)).as("수신 거부로 행 삭제 (DEC-15)").isNull();
        clock.advance(Duration.ofDays(2));
        Instant resubscribedAt = clock.instant();

        // F-001: 신청 → 인증 메일, 동의 일시 저장
        String token = subscribeAndGetToken(EMAIL);
        assertThat(verificationMails(EMAIL)).hasSize(2);
        assertThat(status(EMAIL)).isEqualTo("PENDING");
        assertThat(((Timestamp) subscriber(EMAIL).get("consented_at")).toInstant())
                .isEqualTo(resubscribedAt);
        assertThat(subscriber(EMAIL).get("unsubscribe_token")).isNotEqualTo(unsubscribeToken);

        // F-003: 열기만 하면 활성화되지 않고, 버튼(POST)으로 활성화
        assertThat(viewName(openLink(token))).isEqualTo("pages/verify");
        assertThat(status(EMAIL)).isEqualTo("PENDING");
        assertThat(viewName(confirm(token))).isEqualTo("pages/verify-done");
        assertThat(status(EMAIL)).isEqualTo("ACTIVE");
    }

    @Test
    void F010_다시_신청할_때도_동의가_없으면_신청되지_않는다() throws Exception {
        subscribeAndActivate(EMAIL);
        perform(post("/unsubscribe").param("token", (String) subscriber(EMAIL).get("unsubscribe_token")));

        MvcResult result = subscribeWithoutConsent(EMAIL);

        assertThat(result.getResponse().getStatus()).isEqualTo(400);
        assertThat(subscriber(EMAIL)).isNull();
        assertThat(verificationMails(EMAIL)).hasSize(1);
    }

    @Test
    void F010_수신_거부_전_인증_링크로는_다시_활성화되지_않는다() throws Exception {
        String oldToken = subscribeAndGetToken(EMAIL);
        confirm(oldToken);
        perform(post("/unsubscribe").param("token", (String) subscriber(EMAIL).get("unsubscribe_token")));

        assertThat(viewName(confirm(oldToken))).isEqualTo("pages/verify-expired");
        assertThat(subscriber(EMAIL)).isNull();
    }
}
