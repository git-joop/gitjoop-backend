package com.gitjoop.mail.check;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.springframework.test.web.client.ExpectedCount.once;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;

import com.gitjoop.core.port.OperatorAlertPort;
import com.gitjoop.core.testsupport.TestGitjoopProperties;
import com.gitjoop.core.view.AlertType;
import com.gitjoop.mail.alert.DiscordOperatorAlertSender;
import com.gitjoop.mail.alert.OperatorAlertContent;
import com.gitjoop.mail.alert.OperatorAlertException;
import com.gitjoop.mail.send.MailSendException;
import com.gitjoop.mail.send.MailSendResult;
import com.gitjoop.mail.send.MailSender;
import com.gitjoop.mail.send.OutgoingMail;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;

/**
 * BE-061 수용 기준: 앱 시작·배치 시작 때의 외부 연동 확인 순서와 알림 내용 (01-backend-setup.md §5.5 "정한 것 1·4·5").
 * 어떤 실패에도 예외가 밖으로 나가지 않고, 알림·메일·로그에 운영자 주소·웹훅 주소·Resend 응답 {@code message}가 없다.
 */
@ExtendWith(OutputCaptureExtension.class)
class IntegrationCheckServiceTest {

    static final String OPERATOR = TestGitjoopProperties.OPERATOR_ADDRESS_VALUE;
    static final String FROM = TestGitjoopProperties.FROM_ADDRESS_VALUE;
    static final String WEBHOOK = TestGitjoopProperties.DISCORD_WEBHOOK_URL_VALUE;
    /** 2026-12-12 05:00 KST. */
    static final Clock CLOCK = Clock.fixed(Instant.parse("2026-12-11T20:00:00Z"), ZoneOffset.UTC);

    static final LocalDate TODAY = LocalDate.of(2026, 12, 12);
    static final String MESSAGE_ID = "4ef9a417-02e9-4d39-ad75-9611e0fcc33c";
    /** Resend 오류 응답의 {@code message} 칸. 주소가 들어 있을 수 있어 어디에도 나오면 안 된다. */
    static final String RESEND_ERROR_MESSAGE = "The gitjoop.test domain is not verified for " + OPERATOR;

    static final String RESEND_FAILURE = "Resend 발송 요청이 실패했습니다: HTTP 403 validation_error";
    static final String DISCORD_FAILURE_SUBJECT = "[깃줍 운영] 디스코드 연결 확인 실패 12/12";

    final FakeMail mail = new FakeMail();
    final FakeAlerts alerts = new FakeAlerts();
    CapturedOutput output;

    IntegrationCheckService service() {
        return service(alerts);
    }

    IntegrationCheckService service(OperatorAlertPort port) {
        return new IntegrationCheckService(mail, port, CLOCK, "깃줍", FROM, OPERATOR);
    }

    @AfterEach
    void 비밀값이_알림_메일_로그에_없다() {
        List<String> texts = new ArrayList<>();
        alerts.sent.forEach(a -> texts.add(OperatorAlertContent.of("깃줍", a.type(), a.date(), a.message())));
        mail.sent.forEach(m -> texts.add(m.subject() + "\n" + m.text()));
        if (output != null) {
            texts.add(output.getAll());
        }
        for (String text : texts) {
            assertThat(text)
                    .doesNotContain(OPERATOR)
                    .doesNotContain(WEBHOOK)
                    .doesNotContain("discord.test")
                    .doesNotContain(RESEND_ERROR_MESSAGE);
        }
    }

    static MailSendException resend403() {
        HttpClientErrorException cause = HttpClientErrorException.create(
                HttpStatus.FORBIDDEN,
                "Forbidden",
                new HttpHeaders(),
                ("{\"statusCode\":403,\"name\":\"validation_error\",\"message\":\"" + RESEND_ERROR_MESSAGE + "\"}")
                        .getBytes(StandardCharsets.UTF_8),
                StandardCharsets.UTF_8);
        return new MailSendException(RESEND_FAILURE, cause);
    }

    static OperatorAlertException discord404() {
        return new OperatorAlertException("디스코드 웹훅 요청이 실패했습니다: DEPLOY_DONE (HTTP 404)", "HTTP 404");
    }

    // ── 앱 시작 ──

    @Test
    void 앱_시작_둘_다_정상이면_테스트_주소로_1통_DEPLOY_DONE_1통_운영자_메일_0통(CapturedOutput output) {
        this.output = output;

        service().checkOnStartup();

        assertThat(mail.sent).singleElement().satisfies(m -> {
            assertThat(m.from()).isEqualTo(FROM);
            assertThat(m.to()).isEqualTo("delivered+deploy@resend.dev");
            assertThat(m.subject()).isEqualTo("[깃줍 운영] Resend 연결 확인");
            assertThat(m.text()).isEqualTo("깃줍 Resend 연결 확인 메일입니다.");
            assertThat(m.html()).isNull();
            assertThat(m.headers()).isEmpty();
        });
        assertThat(alerts.sent).singleElement().satisfies(a -> {
            assertThat(a.type()).isEqualTo(AlertType.DEPLOY_DONE);
            assertThat(a.date()).isEqualTo(TODAY);
            assertThat(a.message()).isEqualTo("Resend: 정상 (메시지 ID " + MESSAGE_ID + ")\n디스코드: 정상");
        });
        assertThat(alerts.checks).isZero();
        assertThat(OperatorAlertContent.of(
                        "깃줍",
                        AlertType.DEPLOY_DONE,
                        TODAY,
                        alerts.sent.getFirst().message()))
                .startsWith("[깃줍 운영] 운영 배포 완료 12/12\n\n");
    }

    @Test
    void 앱_시작_Resend가_403이면_DEPLOY_DONE에_실패와_오류_내용이_있고_운영자_메일_0통(CapturedOutput output) {
        this.output = output;
        mail.failure = m -> resend403();

        service().checkOnStartup();

        assertThat(mail.attempts).extracting(OutgoingMail::to).containsExactly("delivered+deploy@resend.dev");
        assertThat(alerts.sent).singleElement().satisfies(a -> {
            assertThat(a.type()).isEqualTo(AlertType.DEPLOY_DONE);
            assertThat(a.message())
                    .contains("Resend: 실패 — ", "HTTP 403 validation_error")
                    .isEqualTo("Resend: 실패 — " + RESEND_FAILURE + "\n디스코드: 정상");
        });
        assertThat(mail.sent).isEmpty();
    }

    @Test
    void 앱_시작_디스코드_실패_Resend_정상이면_운영자_주소로_디스코드_연결_확인_실패_메일_1통(CapturedOutput output) {
        this.output = output;
        alerts.sendFailure = IntegrationCheckServiceTest::discord404;

        service().checkOnStartup();

        assertThat(alerts.attempts).containsExactly(AlertType.DEPLOY_DONE);
        assertThat(mail.sent).hasSize(2);
        OutgoingMail operatorMail = mail.sent.get(1);
        assertThat(operatorMail.from()).isEqualTo(FROM);
        assertThat(operatorMail.to()).isEqualTo(OPERATOR);
        assertThat(operatorMail.subject()).isEqualTo(DISCORD_FAILURE_SUBJECT);
        assertThat(operatorMail.html()).isNull();
        assertThat(operatorMail.headers()).isEmpty();
        assertThat(operatorMail.text())
                .isEqualTo(DISCORD_FAILURE_SUBJECT + "\n\n운영 배포 직후 디스코드 웹훅 확인이 실패했습니다: HTTP 404"
                        + "\n\n이 문제가 풀릴 때까지 운영자 알림이 디스코드로 오지 않습니다."
                        + " 웹훅이 지워졌으면 새 웹훅 주소를 DISCORD_WEBHOOK_URL에 넣고 운영 앱을 다시 띄워 주세요.");
        // 받는 주소 칸 말고 본문에는 운영자 주소가 없다
        assertThat(operatorMail.subject() + operatorMail.text()).doesNotContain(OPERATOR);
    }

    @Test
    void 앱_시작_디스코드가_실제_구현에서_404면_메일_본문에_HTTP_404만_있고_웹훅_주소가_없다(CapturedOutput output) {
        this.output = output;
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer discord = MockRestServiceServer.bindTo(builder).build();
        discord.expect(once(), requestTo(WEBHOOK))
                .andExpect(method(HttpMethod.POST))
                .andRespond(withStatus(HttpStatus.NOT_FOUND));

        service(new DiscordOperatorAlertSender(builder, WEBHOOK, "깃줍")).checkOnStartup();

        discord.verify();
        assertThat(mail.sent).hasSize(2);
        assertThat(mail.sent.get(1).text())
                .contains("운영 배포 직후 디스코드 웹훅 확인이 실패했습니다: HTTP 404\n")
                .doesNotContain(WEBHOOK)
                .doesNotContain("discord.test");
    }

    @Test
    void 앱_시작_둘_다_실패하면_운영자_메일을_보내려_하지_않고_예외가_나가지_않는다(CapturedOutput output) {
        this.output = output;
        mail.failure = m -> resend403();
        alerts.sendFailure = IntegrationCheckServiceTest::discord404;

        assertThatCode(() -> service().checkOnStartup()).doesNotThrowAnyException();

        assertThat(mail.attempts).extracting(OutgoingMail::to).containsExactly("delivered+deploy@resend.dev");
        assertThat(alerts.attempts).containsExactly(AlertType.DEPLOY_DONE);
        assertThat(output.getAll()).contains("모두 실패");
    }

    @Test
    void 앱_시작_운영자_메일_발송이_실패해도_예외가_나가지_않는다(CapturedOutput output) {
        this.output = output;
        alerts.sendFailure = IntegrationCheckServiceTest::discord404;
        mail.failure = m -> m.to().equals(OPERATOR) ? resend403() : null;

        assertThatCode(() -> service().checkOnStartup()).doesNotThrowAnyException();

        assertThat(mail.attempts).extracting(OutgoingMail::to).containsExactly("delivered+deploy@resend.dev", OPERATOR);
    }

    // ── 배치 시작 ──

    @Test
    void 배치_시작_둘_다_정상이면_테스트_주소로_1통_checkConnection_1번_sendAlert_0번_운영자_메일_0통(CapturedOutput output) {
        this.output = output;

        service().checkOnBatchStart(TODAY);

        assertThat(mail.sent).singleElement().satisfies(m -> {
            assertThat(m.to()).isEqualTo("delivered+batch@resend.dev");
            assertThat(m.subject()).isEqualTo("[깃줍 운영] Resend 연결 확인");
            assertThat(m.html()).isNull();
            assertThat(m.headers()).isEmpty();
        });
        assertThat(alerts.checks).isEqualTo(1);
        assertThat(alerts.attempts).isEmpty();
    }

    @Test
    void 배치_시작_Resend만_실패하면_RESEND_CHECK_FAILED_1통(CapturedOutput output) {
        this.output = output;
        mail.failure = m -> resend403();

        service().checkOnBatchStart(TODAY);

        assertThat(alerts.checks).isEqualTo(1);
        assertThat(alerts.sent).singleElement().satisfies(a -> {
            assertThat(a.type()).isEqualTo(AlertType.RESEND_CHECK_FAILED);
            assertThat(a.date()).isEqualTo(TODAY);
            assertThat(a.message())
                    .isEqualTo("05:00 배치 시작 때 Resend 연결 확인이 실패했습니다: " + RESEND_FAILURE
                            + "\n\n수집·분석은 그대로 하고 08:00 발송도 그대로 시도합니다."
                            + " RESEND_API_KEY와 보내는 도메인 인증을 확인해 주세요.");
        });
        assertThat(mail.attempts).extracting(OutgoingMail::to).containsExactly("delivered+batch@resend.dev");
    }

    @Test
    void 배치_시작_디스코드만_실패하면_운영자_메일_DISCORD_CHECK_FAILED_1통(CapturedOutput output) {
        this.output = output;
        alerts.checkFailure = IntegrationCheckServiceTest::discord404;

        service().checkOnBatchStart(TODAY);

        assertThat(alerts.attempts).isEmpty();
        assertThat(mail.sent).hasSize(2);
        OutgoingMail operatorMail = mail.sent.get(1);
        assertThat(operatorMail.to()).isEqualTo(OPERATOR);
        assertThat(operatorMail.subject()).isEqualTo(DISCORD_FAILURE_SUBJECT);
        assertThat(operatorMail.text())
                .startsWith(DISCORD_FAILURE_SUBJECT + "\n\n05:00 배치 시작 때 디스코드 웹훅 확인이 실패했습니다: HTTP 404\n\n")
                .contains("05:00 배치 시작 때");
        assertThat(operatorMail.html()).isNull();
        assertThat(operatorMail.headers()).isEmpty();
    }

    @Test
    void 배치_시작_디스코드가_다른_예외면_클래스_이름_사슬을_넣는다(CapturedOutput output) {
        this.output = output;
        alerts.checkFailure = () -> new IllegalStateException(WEBHOOK, new RuntimeException(WEBHOOK));

        service().checkOnBatchStart(TODAY);

        assertThat(mail.sent.get(1).text()).contains("디스코드 웹훅 확인이 실패했습니다: IllegalStateException ← RuntimeException\n");
    }

    @Test
    void 배치_시작_둘_다_실패하면_아무것도_보내지_않고_예외가_나가지_않는다(CapturedOutput output) {
        this.output = output;
        mail.failure = m -> resend403();
        alerts.checkFailure = IntegrationCheckServiceTest::discord404;

        assertThatCode(() -> service().checkOnBatchStart(TODAY)).doesNotThrowAnyException();

        assertThat(mail.attempts).extracting(OutgoingMail::to).containsExactly("delivered+batch@resend.dev");
        assertThat(alerts.attempts).isEmpty();
        assertThat(alerts.checks).isEqualTo(1);
    }

    @Test
    void 배치_시작_실패_알림이_실패해도_예외가_나가지_않는다(CapturedOutput output) {
        this.output = output;
        mail.failure = m -> resend403();
        alerts.sendFailure = IntegrationCheckServiceTest::discord404;

        assertThatCode(() -> service().checkOnBatchStart(TODAY)).doesNotThrowAnyException();

        assertThat(alerts.attempts).containsExactly(AlertType.RESEND_CHECK_FAILED);
    }

    // ── 어떤 RuntimeException도 밖으로 나가지 않는다 ──

    static Stream<Arguments> 가짜_예외() {
        List<Supplier<RuntimeException>> failures = List.of(
                IllegalStateException::new,
                NullPointerException::new,
                () -> new UnsupportedOperationException("x"),
                IntegrationCheckServiceTest::resend403,
                IntegrationCheckServiceTest::discord404);
        List<Arguments> args = new ArrayList<>();
        for (Supplier<RuntimeException> f : failures) {
            String name = f.get().getClass().getSimpleName();
            args.add(Arguments.of(name + " 메일", f, null, null));
            args.add(Arguments.of(name + " 알림", null, f, null));
            args.add(Arguments.of(name + " 확인", null, null, f));
            args.add(Arguments.of(name + " 모두", f, f, f));
            args.add(Arguments.of(name + " 알림·확인", null, f, f));
        }
        return args.stream();
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("가짜_예외")
    void 가짜가_어떤_RuntimeException을_던져도_밖으로_나가지_않는다(
            String name,
            Supplier<RuntimeException> mailFailure,
            Supplier<RuntimeException> sendFailure,
            Supplier<RuntimeException> checkFailure) {
        mail.failure = mailFailure == null ? null : m -> mailFailure.get();
        alerts.sendFailure = sendFailure;
        alerts.checkFailure = checkFailure;

        assertThatCode(() -> service().checkOnStartup()).doesNotThrowAnyException();
        assertThatCode(() -> service().checkOnBatchStart(TODAY)).doesNotThrowAnyException();
    }

    @Test
    void 받은_메시지_ID가_null이거나_결과가_null이어도_예외가_나가지_않는다() {
        MailSender nullResult = m -> null;
        IntegrationCheckService service = new IntegrationCheckService(nullResult, alerts, CLOCK, "깃줍", FROM, OPERATOR);

        assertThatCode(service::checkOnStartup).doesNotThrowAnyException();
        assertThatCode(() -> service.checkOnBatchStart(TODAY)).doesNotThrowAnyException();
    }

    // ── 가짜 ──

    /** 보낸 메일을 기록하는 가짜. {@link #failure}가 예외를 돌려주면 그 메일은 실패한다. */
    static final class FakeMail implements MailSender {
        final List<OutgoingMail> attempts = new ArrayList<>();
        final List<OutgoingMail> sent = new ArrayList<>();
        Function<OutgoingMail, RuntimeException> failure;

        @Override
        public MailSendResult send(OutgoingMail mail) {
            attempts.add(mail);
            RuntimeException e = failure == null ? null : failure.apply(mail);
            if (e != null) {
                throw e;
            }
            sent.add(mail);
            return new MailSendResult(MESSAGE_ID);
        }
    }

    /** 운영자 알림을 기록하는 가짜. {@code sendAlert}·{@code checkConnection} 실패를 따로 켤 수 있다. */
    static final class FakeAlerts implements OperatorAlertPort {
        record Sent(AlertType type, LocalDate date, String message) {}

        final List<AlertType> attempts = new ArrayList<>();
        final List<Sent> sent = new ArrayList<>();
        int checks;
        Supplier<RuntimeException> sendFailure;
        Supplier<RuntimeException> checkFailure;

        @Override
        public void sendAlert(AlertType type, LocalDate date, String message) {
            attempts.add(type);
            if (sendFailure != null) {
                throw sendFailure.get();
            }
            sent.add(new Sent(type, date, message));
        }

        @Override
        public void checkConnection() {
            checks++;
            if (checkFailure != null) {
                throw checkFailure.get();
            }
        }
    }
}
