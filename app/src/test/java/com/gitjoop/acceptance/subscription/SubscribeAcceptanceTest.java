package com.gitjoop.acceptance.subscription;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

import com.gitjoop.acceptance.support.RecordingMailSender.SentMail;
import com.gitjoop.core.testsupport.TestGitjoopProperties;
import com.gitjoop.core.view.SubscribeError;
import com.gitjoop.core.view.SubscribeForm;
import java.sql.Timestamp;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.test.web.servlet.MvcResult;

/**
 * 구독 신청 인수 테스트 (TE-002): F-001 구독 신청, F-002 신청 결과 안내.
 * 하루 발송 제한(F-027)은 {@link VerificationMailLimitAcceptanceTest}.
 */
class SubscribeAcceptanceTest extends SubscriptionAcceptanceSupport {

    // ── F-001 ─────────────────────────────────────────────────────

    @ParameterizedTest
    @ValueSource(
            strings = {
                "not-an-email",
                "user@localhost",
                "user@@example.test",
                ".user@example.test",
                "us..er@example.test",
                "사용자@example.test",
                "user@예시.test",
                ""
            })
    void F001_이메일_형식이_아니면_신청되지_않고_안내_문구가_나온다(String email) throws Exception {
        MvcResult result = subscribe(email);

        assertThat(result.getResponse().getStatus()).isEqualTo(400);
        assertThat(viewName(result)).isEqualTo("pages/subscribe");
        assertThat(errors(result)).containsExactly(SubscribeError.INVALID_EMAIL);
        assertThat(result.getModelAndView().getModel().get("form"))
                .isEqualTo(new SubscribeForm(email, true, Set.of(SubscribeError.INVALID_EMAIL)));
        assertThat(subscriberCount()).isZero();
        assertThat(mailSender.attempts()).isEmpty();
    }

    @Test
    void F001_동의에_체크하지_않으면_신청되지_않는다() throws Exception {
        MvcResult result = subscribeWithoutConsent("reader@example.test");

        assertThat(result.getResponse().getStatus()).isEqualTo(400);
        assertThat(viewName(result)).isEqualTo("pages/subscribe");
        assertThat(errors(result)).containsExactly(SubscribeError.CONSENT_REQUIRED);
        assertThat(subscriberCount()).isZero();
        assertThat(mailSender.attempts()).isEmpty();
    }

    @Test
    void F001_형식_오류이고_동의도_없으면_두_안내가_모두_나오고_신청되지_않는다() throws Exception {
        MvcResult result = subscribeWithoutConsent("not-an-email");

        assertThat(result.getResponse().getStatus()).isEqualTo(400);
        assertThat(errors(result))
                .containsExactlyInAnyOrder(SubscribeError.INVALID_EMAIL, SubscribeError.CONSENT_REQUIRED);
        assertThat(subscriberCount()).isZero();
        assertThat(mailSender.attempts()).isEmpty();
    }

    @Test
    void F001_신청하면_인증_메일이_발송되고_동의_일시가_저장된다() throws Exception {
        MvcResult result = subscribe("reader@example.test");

        assertThat(result.getResponse().getStatus()).isEqualTo(303);
        assertThat(result.getResponse().getHeader("Location")).isEqualTo("/subscribe/sent");

        List<SentMail> mails = verificationMails("reader@example.test");
        assertThat(mails).hasSize(1);
        SentMail mail = mails.getFirst();
        assertThat(mail.mail().from()).isEqualTo(TestGitjoopProperties.FROM_ADDRESS_VALUE);
        assertThat(mail.mail().subject()).isNotBlank();
        assertThat(tokenOf(mail)).isNotBlank();

        Map<String, Object> row = subscriber("reader@example.test");
        assertThat(row).isNotNull();
        assertThat(row.get("status")).isEqualTo("PENDING");
        assertThat(((Timestamp) row.get("consented_at")).toInstant()).isEqualTo(clock.instant());
        assertThat(row.get("activated_at")).isNull();
    }

    @Test
    void F001_앞뒤_공백과_대문자는_정리해서_같은_주소로_다룬다() throws Exception {
        subscribe("  Reader@Example.TEST ");

        assertThat(subscriber("reader@example.test")).isNotNull();
        assertThat(subscriberCount()).isEqualTo(1);
        assertThat(verificationMails("reader@example.test")).hasSize(1);
    }

    @Test
    void F001_신청_후_결과_안내_화면이_나온다() throws Exception {
        MvcResult result = perform(get("/subscribe/sent"));

        assertThat(result.getResponse().getStatus()).isEqualTo(200);
        assertThat(viewName(result)).isEqualTo("pages/subscribe-sent");
    }

    // ── F-002 ─────────────────────────────────────────────────────

    @Test
    void F002_새_주소_인증_대기_이미_구독_제한_초과의_응답이_모두_같다() throws Exception {
        // 준비: 인증 대기 주소, 이미 구독 중인 주소, 오늘 인증 메일을 3번 받은 주소
        subscribe("pending@example.test");
        subscribeAndActivate("active@example.test");
        for (int i = 0; i < 3; i++) {
            subscribe("limited@example.test");
        }
        assertThat(verificationMails("limited@example.test")).hasSize(3);
        int mailsBefore = mailSender.sent().size();

        Response newAddress = Response.of(subscribe("new@example.test"));
        Response pending = Response.of(subscribe("pending@example.test"));
        Response active = Response.of(subscribe("active@example.test"));
        Response limited = Response.of(subscribe("limited@example.test"));

        assertThat(newAddress.status()).isEqualTo(303);
        assertThat(newAddress.location()).isEqualTo("/subscribe/sent");
        assertThat(List.of(pending, active, limited))
                .allSatisfy(r -> assertThat(r).isEqualTo(newAddress));
        // 새 주소와 인증 대기 주소에만 메일이 나갔다 (이미 구독·제한 초과는 보내지 않음)
        assertThat(mailSender.sent().subList(mailsBefore, mailSender.sent().size()))
                .extracting(m -> m.mail().to())
                .containsExactly("new@example.test", "pending@example.test");
    }

    @Test
    void F002_인증_메일_발송이_실패해도_같은_응답이다() throws Exception {
        Response ok = Response.of(subscribe("ok@example.test"));
        mailSender.failFor("broken@example.test");

        Response failed = Response.of(subscribe("broken@example.test"));

        assertThat(failed).isEqualTo(ok);
        assertThat(mailSender.attempts()).extracting(m -> m.to()).contains("broken@example.test");
        assertThat(status("broken@example.test")).isEqualTo("PENDING");
    }

    @Test
    void F002_이미_구독_중인_주소에는_인증_메일을_다시_보내지_않는다() throws Exception {
        subscribeAndActivate("active@example.test");
        Map<String, Object> before = subscriber("active@example.test");
        clock.advance(Duration.ofHours(1));

        MvcResult result = subscribe("active@example.test");

        assertThat(result.getResponse().getStatus()).isEqualTo(303);
        assertThat(verificationMails("active@example.test")).hasSize(1);
        assertThat(subscriber("active@example.test")).isEqualTo(before);
    }

    @SuppressWarnings("unchecked")
    private static java.util.Set<SubscribeError> errors(MvcResult result) {
        return (java.util.Set<SubscribeError>)
                result.getModelAndView().getModel().get("errors");
    }
}
