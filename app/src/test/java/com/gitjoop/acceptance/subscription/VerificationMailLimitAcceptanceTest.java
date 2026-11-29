package com.gitjoop.acceptance.subscription;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** 인증 메일 하루 발송 제한 인수 테스트 (TE-002, F-027). "하루"는 KST 날짜다 (02-architecture.md §4.4). */
class VerificationMailLimitAcceptanceTest extends SubscriptionAcceptanceSupport {

    private static final String EMAIL = "limit@example.test";

    @Test
    void F027_같은_주소로_보내는_인증_메일은_하루_3번까지다() throws Exception {
        Response first = Response.of(subscribe(EMAIL));
        clock.advance(Duration.ofMinutes(10));
        subscribe(EMAIL);
        clock.advance(Duration.ofMinutes(10));
        subscribe(EMAIL);
        assertThat(verificationMails(EMAIL)).hasSize(3);
        String thirdToken = tokenOf(verificationMails(EMAIL).getLast());
        Map<String, Object> afterThird = subscriber(EMAIL);

        clock.advance(Duration.ofMinutes(10));
        Response fourth = Response.of(subscribe(EMAIL));

        // 넘으면 인증 메일을 보내지 않고 F-002와 같은 안내
        assertThat(verificationMails(EMAIL)).hasSize(3);
        assertThat(mailSender.attempts()).hasSize(3);
        assertThat(fourth).isEqualTo(first);
        assertThat(fourth.location()).isEqualTo("/subscribe/sent");
        // 아무것도 바꾸지 않으므로 세 번째 메일의 링크가 계속 유효하다
        assertThat(subscriber(EMAIL)).isEqualTo(afterThird);
        assertThat(viewName(openLink(thirdToken))).isEqualTo("pages/verify");
        assertThat(viewName(confirm(thirdToken))).isEqualTo("pages/verify-done");
        assertThat(status(EMAIL)).isEqualTo("ACTIVE");
    }

    @Test
    void F027_KST_자정이_지나면_다시_보낸다() throws Exception {
        LocalDate day = clock.today();
        clock.set(day, LocalTime.of(23, 0));
        for (int i = 0; i < 3; i++) {
            subscribe(EMAIL);
        }
        clock.set(day, LocalTime.of(23, 59, 59));
        subscribe(EMAIL);
        assertThat(verificationMails(EMAIL)).hasSize(3);

        clock.set(day.plusDays(1), LocalTime.MIDNIGHT);
        subscribe(EMAIL);

        assertThat(verificationMails(EMAIL)).hasSize(4);
        String newest = tokenOf(verificationMails(EMAIL).getLast());
        assertThat(viewName(openLink(newest))).isEqualTo("pages/verify");
    }

    @Test
    void F027_제한은_주소마다_따로_센다() throws Exception {
        for (int i = 0; i < 4; i++) {
            subscribe(EMAIL);
        }

        subscribe("other@example.test");

        assertThat(verificationMails(EMAIL)).hasSize(3);
        assertThat(verificationMails("other@example.test")).hasSize(1);
    }
}
