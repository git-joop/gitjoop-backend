package com.gitjoop.acceptance.subscription;

import static org.assertj.core.api.Assertions.assertThat;

import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MvcResult;

/** 이메일 인증 인수 테스트 (TE-002): F-003 이메일 인증, F-004 인증 재요청. */
class VerificationAcceptanceTest extends SubscriptionAcceptanceSupport {

    private static final String EMAIL = "reader@example.test";
    private static final Duration TTL = Duration.ofHours(24);

    // ── F-003 ─────────────────────────────────────────────────────

    @Test
    void F003_링크를_GET으로_열기만_하면_활성화되지_않는다() throws Exception {
        String token = subscribeAndGetToken(EMAIL);

        MvcResult opened = openLink(token);
        openLink(token);
        clock.advance(Duration.ofHours(1));
        openLink(token);

        assertThat(opened.getResponse().getStatus()).isEqualTo(200);
        assertThat(viewName(opened)).isEqualTo("pages/verify");
        assertThat(opened.getModelAndView().getModel().get("token")).isEqualTo(token);
        assertThat(status(EMAIL)).isEqualTo("PENDING");
        assertThat(subscriber(EMAIL).get("activated_at")).isNull();
    }

    @Test
    void F003_구독_확인_버튼을_누르면_POST_구독이_활성화된다() throws Exception {
        String token = subscribeAndGetToken(EMAIL);
        assertThat(viewName(openLink(token))).isEqualTo("pages/verify");
        clock.advance(Duration.ofMinutes(5));
        Instant confirmedAt = clock.instant();

        MvcResult result = confirm(token);

        assertThat(result.getResponse().getStatus()).isEqualTo(200);
        assertThat(viewName(result)).isEqualTo("pages/verify-done");
        assertThat(status(EMAIL)).isEqualTo("ACTIVE");
        assertThat(((Timestamp) subscriber(EMAIL).get("activated_at")).toInstant())
                .isEqualTo(confirmedAt);
    }

    @Test
    void F003_인증_링크는_발송_후_24시간_그_순간까지_유효하다() throws Exception {
        String token = subscribeAndGetToken(EMAIL);
        clock.advance(TTL);

        assertThat(viewName(openLink(token))).isEqualTo("pages/verify");
        assertThat(viewName(confirm(token))).isEqualTo("pages/verify-done");
        assertThat(status(EMAIL)).isEqualTo("ACTIVE");
    }

    @Test
    void F003_24시간이_지난_링크는_다시_신청하라는_안내를_보여주고_활성화되지_않는다() throws Exception {
        String token = subscribeAndGetToken(EMAIL);
        clock.advance(TTL.plusSeconds(1));

        MvcResult opened = openLink(token);
        MvcResult confirmed = confirm(token);

        // W5 인증 만료·무효 화면 = "다시 신청해 주세요" 안내 (04-ui-design.md §7.4). 문구는 FE-003 템플릿이 쓴다.
        assertThat(opened.getResponse().getStatus()).isEqualTo(200);
        assertThat(viewName(opened)).isEqualTo("pages/verify-expired");
        assertThat(confirmed.getResponse().getStatus()).isEqualTo(200);
        assertThat(viewName(confirmed)).isEqualTo("pages/verify-expired");
        assertThat(status(EMAIL)).isEqualTo("PENDING");
        assertThat(subscriber(EMAIL).get("activated_at")).isNull();
    }

    @Test
    void F003_모르는_토큰은_만료와_같은_안내를_보여준다() throws Exception {
        subscribeAndGetToken(EMAIL);

        assertThat(viewName(openLink("unknown-token"))).isEqualTo("pages/verify-expired");
        assertThat(viewName(confirm("unknown-token"))).isEqualTo("pages/verify-expired");
        assertThat(status(EMAIL)).isEqualTo("PENDING");
    }

    // ── F-004 ─────────────────────────────────────────────────────

    @Test
    void F004_인증_대기_중인_주소로_다시_신청하면_새_인증_메일을_보내고_이전_링크는_무효가_된다() throws Exception {
        String oldToken = subscribeAndGetToken(EMAIL);
        clock.advance(Duration.ofMinutes(30));

        String newToken = subscribeAndGetToken(EMAIL);

        assertThat(verificationMails(EMAIL)).hasSize(2);
        assertThat(newToken).isNotEqualTo(oldToken);
        assertThat(subscriberCount()).isEqualTo(1);
        assertThat(viewName(openLink(oldToken))).isEqualTo("pages/verify-expired");
        assertThat(viewName(confirm(oldToken))).isEqualTo("pages/verify-expired");
        assertThat(status(EMAIL)).isEqualTo("PENDING");

        assertThat(viewName(openLink(newToken))).isEqualTo("pages/verify");
        assertThat(viewName(confirm(newToken))).isEqualTo("pages/verify-done");
        assertThat(status(EMAIL)).isEqualTo("ACTIVE");
    }

    @Test
    void F004_새_링크는_다시_신청한_때부터_24시간_유효하고_동의_일시도_바뀐다() throws Exception {
        subscribeAndGetToken(EMAIL);
        clock.advance(Duration.ofHours(20));
        Instant resubscribedAt = clock.instant();

        String newToken = subscribeAndGetToken(EMAIL);
        assertThat(((Timestamp) subscriber(EMAIL).get("consented_at")).toInstant())
                .isEqualTo(resubscribedAt);

        clock.advance(TTL); // 첫 신청 후 44시간, 다시 신청 후 24시간
        assertThat(viewName(openLink(newToken))).isEqualTo("pages/verify");
        clock.advance(Duration.ofSeconds(1));
        assertThat(viewName(openLink(newToken))).isEqualTo("pages/verify-expired");
    }
}
