package com.gitjoop.mail.send;

import static com.gitjoop.mail.support.MailTestSupport.BASE_URL;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withException;

import com.gitjoop.core.port.MailDeliveryException;
import com.gitjoop.core.port.OperatorAlertPort;
import com.gitjoop.core.port.VerificationMailPort;
import com.gitjoop.core.subscription.SubscriberRepository;
import com.gitjoop.core.view.AlertType;
import com.gitjoop.core.view.DigestView;
import com.gitjoop.core.view.sample.SampleViews;
import com.gitjoop.mail.render.MailContentRenderer;
import com.gitjoop.mail.support.MailTestSupport;
import java.net.SocketTimeoutException;
import java.time.LocalDate;
import java.util.Optional;
import java.util.function.Consumer;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;
import org.thymeleaf.exceptions.TemplateInputException;

/**
 * 수용 기준:
 * - 템플릿 오류·Resend 오류·타임아웃 등 어떤 실패에서도 두 포트는 MailDeliveryException만 던진다 (02-architecture.md §5).
 * - 렌더러나 MailSender가 MailSendException이 아닌 RuntimeException을 던져도 DailyMailService의 두 메서드는
 *   MailSendException만 던진다 (01-backend-setup.md §5.2).
 */
class MailFailureContractTest {

    private static final LocalDate DAY = LocalDate.of(2026, 11, 25);
    private final DigestView digest = new SampleViews(BASE_URL).digestFull();
    private final SubscriberRepository subscribers = mock(SubscriberRepository.class);

    {
        when(subscribers.findByUnsubscribeToken(anyString())).thenReturn(Optional.empty());
    }

    /** 모든 메일 종류에서 템플릿 오류가 나는 렌더러. */
    private static MailContentRenderer brokenTemplates() {
        MailContentRenderer contents = mock(MailContentRenderer.class);
        TemplateInputException error = new TemplateInputException("템플릿을 읽지 못함");
        when(contents.daily(any(), anyString())).thenThrow(error);
        when(contents.verification(anyString())).thenThrow(error);
        when(contents.operatorAlert(any())).thenThrow(error);
        return contents;
    }

    private static final MailSender ILLEGAL_ARGUMENT = mail -> {
        throw new IllegalArgumentException("예상하지 못한 오류");
    };

    /** Resend가 응답하지 않아 타임아웃이 난 경우. */
    private static MailSender timingOutResend() {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        server.expect(requestTo("https://api.resend.test/emails"))
                .andRespond(withException(new SocketTimeoutException("Read timed out")));
        return new ResendMailSender(builder, "re_test", "https://api.resend.test");
    }

    private static void sendBoth(MailContentRenderer contents, MailSender sender,
                                 Consumer<Throwable> verificationCheck, Consumer<Throwable> alertCheck) {
        VerificationMailPort verification = new VerificationMailSender(contents, sender, MailTestSupport.properties());
        OperatorAlertPort alert = new OperatorAlertMailSender(contents, sender, MailTestSupport.properties());
        verificationCheck.accept(catchThrowableOf(() -> verification.sendVerificationMail("n@example.com",
                BASE_URL + "/subscribe/verify?token=v")));
        alertCheck.accept(catchThrowableOf(() -> alert.sendAlert(AlertType.COLLECT_FAILED, DAY, "실패")));
    }

    private static Throwable catchThrowableOf(Runnable call) {
        try {
            call.run();
        } catch (Throwable t) {
            return t;
        }
        throw new AssertionError("예외가 나야 한다");
    }

    private static Consumer<Throwable> deliveryFailureCausedBy(Class<? extends Throwable> cause) {
        return t -> assertThat(t).isExactlyInstanceOf(MailDeliveryException.class).hasRootCauseInstanceOf(cause);
    }

    // --- 두 포트: MailDeliveryException만 ---

    @Test
    void 템플릿_오류는_포트에서_MailDeliveryException이다() {
        sendBoth(brokenTemplates(), mail -> new MailSendResult("unused"),
                deliveryFailureCausedBy(TemplateInputException.class),
                deliveryFailureCausedBy(TemplateInputException.class));
    }

    @Test
    void MailSender의_예상하지_못한_RuntimeException도_포트에서_MailDeliveryException이다() {
        sendBoth(MailTestSupport.contents(), ILLEGAL_ARGUMENT,
                deliveryFailureCausedBy(IllegalArgumentException.class),
                deliveryFailureCausedBy(IllegalArgumentException.class));
    }

    @Test
    void Resend_타임아웃은_포트에서_MailDeliveryException이다() {
        MailContentRenderer contents = MailTestSupport.contents();
        assertThatThrownBy(() -> new VerificationMailSender(contents, timingOutResend(), MailTestSupport.properties())
                .sendVerificationMail("n@example.com", BASE_URL + "/subscribe/verify?token=v"))
                .isExactlyInstanceOf(MailDeliveryException.class)
                .hasRootCauseInstanceOf(SocketTimeoutException.class);
        assertThatThrownBy(() -> new OperatorAlertMailSender(contents, timingOutResend(), MailTestSupport.properties())
                .sendAlert(AlertType.SEND_MISSED, DAY, "발송을 시작하지 못했습니다."))
                .isExactlyInstanceOf(MailDeliveryException.class)
                .hasRootCauseInstanceOf(SocketTimeoutException.class);
    }

    @Test
    void 포트_안에서_난_MailDeliveryException은_다시_감싸지_않는다() {
        MailDeliveryException original = new MailDeliveryException("이미 포트 예외", null);
        MailSender sender = mail -> {
            throw original;
        };
        sendBoth(MailTestSupport.contents(), sender,
                t -> assertThat(t).isSameAs(original), t -> assertThat(t).isSameAs(original));
    }

    // --- DailyMailService: MailSendException만 ---

    private DailyMailService daily(MailContentRenderer contents, MailSender sender) {
        return new DailyMailService(contents, sender, MailTestSupport.properties(), subscribers);
    }

    @Test
    void 렌더러_오류는_매일_메일_API에서_MailSendException이다() {
        DailyMailService service = daily(brokenTemplates(), mail -> new MailSendResult("unused"));

        assertThatThrownBy(() -> service.sendToSubscriber(digest, "r@example.com", "t"))
                .isExactlyInstanceOf(MailSendException.class).hasCauseInstanceOf(TemplateInputException.class);
        assertThatThrownBy(() -> service.sendPreview(digest))
                .isExactlyInstanceOf(MailSendException.class).hasCauseInstanceOf(TemplateInputException.class);
    }

    @Test
    void MailSender의_다른_RuntimeException은_매일_메일_API에서_MailSendException이다() {
        DailyMailService service = daily(MailTestSupport.contents(), ILLEGAL_ARGUMENT);

        assertThatThrownBy(() -> service.sendToSubscriber(digest, "r@example.com", "t"))
                .isExactlyInstanceOf(MailSendException.class).hasCauseInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> service.sendPreview(digest))
                .isExactlyInstanceOf(MailSendException.class).hasCauseInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void 미리보기_토큰_조회_오류와_생성_실패도_MailSendException이다() {
        SubscriberRepository broken = mock(SubscriberRepository.class);
        when(broken.findByUnsubscribeToken(anyString())).thenThrow(new DataAccessResourceFailureException("DB 끊김"));
        assertThatThrownBy(() -> new DailyMailService(MailTestSupport.contents(), ILLEGAL_ARGUMENT,
                MailTestSupport.properties(), broken).sendPreview(digest))
                .isExactlyInstanceOf(MailSendException.class)
                .hasCauseInstanceOf(DataAccessResourceFailureException.class);

        SubscriberRepository allTaken = mock(SubscriberRepository.class);
        when(allTaken.findByUnsubscribeToken(anyString()))
                .thenReturn(Optional.of(new com.gitjoop.core.subscription.Subscriber("a@example.com", "same",
                        java.time.Instant.EPOCH)));
        assertThatThrownBy(() -> new DailyMailService(MailTestSupport.contents(), ILLEGAL_ARGUMENT,
                MailTestSupport.properties(), allTaken, () -> "same").sendPreview(digest))
                .isExactlyInstanceOf(MailSendException.class)
                .hasCauseInstanceOf(IllegalStateException.class);
    }

    @Test
    void 정기_메일_실패_문구는_정기_메일을_보내지_못했습니다이다() {
        // BE-017: delivery.failure_reason에 저장되는 고정 문구 (02-architecture.md §2.4)
        DailyMailService service = daily(MailTestSupport.contents(), ILLEGAL_ARGUMENT);

        assertThatThrownBy(() -> service.sendToSubscriber(digest, "r@example.com", "t"))
                .isExactlyInstanceOf(MailSendException.class)
                .hasMessage("정기 메일을 보내지 못했습니다.");
        assertThatThrownBy(() -> service.sendPreview(digest))
                .isExactlyInstanceOf(MailSendException.class)
                .hasMessage("미리보기 메일을 보내지 못했습니다.");
    }

    @Test
    void MailSendException은_그대로_던진다() {
        MailSendException original = new MailSendException("Resend 실패");
        DailyMailService service = daily(MailTestSupport.contents(), mail -> {
            throw original;
        });

        assertThatThrownBy(() -> service.sendToSubscriber(digest, "r@example.com", "t")).isSameAs(original);
        assertThatThrownBy(() -> service.sendPreview(digest)).isSameAs(original);
    }

    @Test
    void Resend_타임아웃은_매일_메일_API에서_MailSendException이다() {
        assertThatThrownBy(() -> daily(MailTestSupport.contents(), timingOutResend())
                .sendToSubscriber(digest, "r@example.com", "t"))
                .isExactlyInstanceOf(MailSendException.class)
                .hasRootCauseInstanceOf(SocketTimeoutException.class);
    }
}
