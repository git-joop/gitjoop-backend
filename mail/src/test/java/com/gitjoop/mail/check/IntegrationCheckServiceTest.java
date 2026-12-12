package com.gitjoop.mail.check;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

import com.gitjoop.core.port.AlertType;
import com.gitjoop.core.port.OperatorAlertPort;
import com.gitjoop.core.testsupport.MutableClock;
import com.gitjoop.core.testsupport.TestGitjoopProperties;
import com.gitjoop.mail.alert.OperatorAlertContent;
import com.gitjoop.mail.alert.OperatorAlertException;
import com.gitjoop.mail.send.MailSendException;
import com.gitjoop.mail.send.MailSendResult;
import com.gitjoop.mail.send.MailSender;
import com.gitjoop.mail.send.OutgoingMail;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;
import java.util.stream.Stream;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * BE-061 수용 기준: 앱 시작·배치 시작 때의 확인 순서와 알림 내용, 어떤 예외도 밖으로 나가지 않음
 * (01-backend-setup.md §5.5 정한 것 1·4·5). 실제 Resend·디스코드를 부르지 않는다.
 */
class IntegrationCheckServiceTest {

    static final String OPERATOR = TestGitjoopProperties.OPERATOR_ADDRESS_VALUE;
    static final String FROM = TestGitjoopProperties.FROM_ADDRESS_VALUE;
    static final String WEBHOOK = TestGitjoopProperties.DISCORD_WEBHOOK_URL_VALUE;
    static final String MESSAGE_ID = "4ef9a417-02e9-4d39-ad75-9611e0fcc33c";
    static final String RESEND_ERROR = "Resend 발송 요청이 실패했습니다: HTTP 403 validation_error";
    static final String RESEND_BODY_MESSAGE = "The gitjoop.test domain is not verified";
    static final LocalDate TODAY = LocalDate.of(2026, 12, 12);

    private final FakeMailSender mail = new FakeMailSender();
    private final FakeAlerts alerts = new FakeAlerts();
    private final MutableClock clock = new MutableClock(LocalDateTime.of(2026, 12, 12, 5, 0));

    private IntegrationCheckService service() {
        return new IntegrationCheckService(mail, alerts, clock, "깃줍", FROM, OPERATOR);
    }

    @Test
    void 앱_시작_둘_다_정상이면_테스트_주소로_1통과_배포_완료_알림_1통을_보내고_운영자_메일은_없다() {
        service().checkOnStartup();

        assertThat(mail.sent).hasSize(1);
        OutgoingMail test = mail.sent.get(0);
        assertThat(test.from()).isEqualTo(FROM);
        assertThat(test.to()).isEqualTo("delivered+deploy@resend.dev");
        assertThat(test.subject()).isEqualTo("[깃줍 운영] Resend 연결 확인");
        assertThat(test.text()).isEqualTo("깃줍 Resend 연결 확인 메일입니다.");
        assertThat(test.html()).isNull();
        assertThat(test.headers()).isEmpty();

        assertThat(alerts.sent).hasSize(1);
        Alert deploy = alerts.sent.get(0);
        assertThat(deploy.type()).isEqualTo(AlertType.DEPLOY_DONE);
        assertThat(deploy.date()).isEqualTo(TODAY);
        assertThat(deploy.message()).isEqualTo("Resend: 정상 (메시지 ID " + MESSAGE_ID + ")\n디스코드: 정상");
        assertThat(alerts.checks).isZero();
        assertThat(mailsTo(OPERATOR)).isEmpty();
    }

    @Test
    void 앱_시작_Resend가_실패하면_배포_완료_알림에_실패와_오류_내용이_있고_운영자_메일은_없다() {
        mail.failure = new MailSendException(RESEND_ERROR);

        service().checkOnStartup();

        assertThat(alerts.sent).singleElement().satisfies(a -> {
            assertThat(a.type()).isEqualTo(AlertType.DEPLOY_DONE);
            assertThat(a.message()).contains("Resend: 실패", "HTTP 403 validation_error", "디스코드: 정상");
            assertThat(a.message()).startsWith("Resend: 실패 — ");
        });
        assertThat(mail.attempts).containsExactly("delivered+deploy@resend.dev");
        assertThat(mailsTo(OPERATOR)).isEmpty();
    }

    @Test
    void 앱_시작_디스코드만_실패하면_운영자_주소로_디스코드_확인_실패_메일_1통() {
        alerts.sendFailure = new OperatorAlertException("디스코드 웹훅 요청이 실패했습니다: DEPLOY_DONE (HTTP 404)", "HTTP 404");

        service().checkOnStartup();

        assertThat(mailsTo(OPERATOR)).singleElement().satisfies(m -> {
            assertThat(m.from()).isEqualTo(FROM);
            assertThat(m.subject()).isEqualTo("[깃줍 운영] 디스코드 연결 확인 실패 12/12");
            assertThat(m.html()).isNull();
            assertThat(m.headers()).isEmpty();
            String expectedMessage = "운영 배포 직후 디스코드 웹훅 확인이 실패했습니다: HTTP 404\n\n"
                    + "이 문제가 풀릴 때까지 운영자 알림이 디스코드로 오지 않습니다."
                    + " 웹훅이 지워졌으면 새 웹훅 주소를 DISCORD_WEBHOOK_URL에 넣고 운영 앱을 다시 띄워 주세요.";
            assertThat(m.text())
                    .isEqualTo(OperatorAlertContent.of("깃줍", AlertType.DISCORD_CHECK_FAILED, TODAY, expectedMessage));
            assertThat(m.text()).doesNotContain(WEBHOOK, "discord.test", OPERATOR);
        });
        assertThat(mail.sent).hasSize(2);
    }

    @Test
    void 앱_시작_둘_다_실패하면_운영자_메일을_보내려_하지_않고_예외가_나가지_않는다() {
        mail.failure = new MailSendException(RESEND_ERROR);
        alerts.sendFailure = new OperatorAlertException("x", "HTTP 404");

        assertThatCode(() -> service().checkOnStartup()).doesNotThrowAnyException();

        assertThat(mail.attempts).containsExactly("delivered+deploy@resend.dev");
        assertThat(alerts.sent).extracting(Alert::type).containsExactly(AlertType.DEPLOY_DONE);
    }

    @Test
    void 배치_시작_둘_다_정상이면_테스트_주소로_1통_확인_1번이고_알림과_운영자_메일은_없다() {
        service().checkOnBatchStart(TODAY);

        assertThat(mail.sent).singleElement().satisfies(m -> {
            assertThat(m.to()).isEqualTo("delivered+batch@resend.dev");
            assertThat(m.subject()).isEqualTo("[깃줍 운영] Resend 연결 확인");
            assertThat(m.html()).isNull();
            assertThat(m.headers()).isEmpty();
        });
        assertThat(alerts.checks).isEqualTo(1);
        assertThat(alerts.sent).isEmpty();
        assertThat(mailsTo(OPERATOR)).isEmpty();
    }

    @Test
    void 배치_시작_Resend만_실패하면_Resend_연결_확인_실패_알림_1통에_오류_내용이_있다() {
        mail.failure = new MailSendException(RESEND_ERROR);

        service().checkOnBatchStart(TODAY);

        assertThat(alerts.sent).singleElement().satisfies(a -> {
            assertThat(a.type()).isEqualTo(AlertType.RESEND_CHECK_FAILED);
            assertThat(a.date()).isEqualTo(TODAY);
            assertThat(a.message())
                    .isEqualTo("05:00 배치 시작 때 Resend 연결 확인이 실패했습니다: " + RESEND_ERROR + "\n\n"
                            + "수집·분석은 그대로 하고 08:00 발송도 그대로 시도합니다. RESEND_API_KEY와 보내는 도메인 인증을 확인해 주세요.");
        });
        assertThat(alerts.checks).isEqualTo(1);
        assertThat(mail.attempts).containsExactly("delivered+batch@resend.dev");
    }

    @Test
    void 배치_시작_디스코드만_실패하면_운영자_메일_1통에_배치_시작_때가_있다() {
        alerts.checkFailure = new OperatorAlertException("디스코드 웹훅 확인 요청이 실패했습니다 (HTTP 404)", "HTTP 404");

        service().checkOnBatchStart(TODAY);

        assertThat(alerts.sent).isEmpty();
        assertThat(mailsTo(OPERATOR)).singleElement().satisfies(m -> {
            assertThat(m.subject()).isEqualTo("[깃줍 운영] 디스코드 연결 확인 실패 12/12");
            assertThat(m.text()).contains("05:00 배치 시작 때 디스코드 웹훅 확인이 실패했습니다: HTTP 404");
            assertThat(m.text()).doesNotContain(WEBHOOK, "discord.test", OPERATOR);
        });
    }

    @Test
    void 배치_시작_둘_다_실패하면_아무것도_보내지_않고_예외가_나가지_않는다() {
        mail.failure = new MailSendException(RESEND_ERROR);
        alerts.checkFailure = new OperatorAlertException("x", "HTTP 404");

        assertThatCode(() -> service().checkOnBatchStart(TODAY)).doesNotThrowAnyException();

        assertThat(mail.attempts).containsExactly("delivered+batch@resend.dev");
        assertThat(alerts.sent).isEmpty();
    }

    @Test
    void 날짜는_KST_오늘이다() {
        clock.set(LocalDateTime.of(2026, 12, 13, 0, 30));
        alerts.checkFailure = new OperatorAlertException("x", "HTTP 404");

        service().checkOnBatchStart(LocalDate.of(2026, 12, 13));

        assertThat(mailsTo(OPERATOR))
                .singleElement()
                .satisfies(m -> assertThat(m.subject()).isEqualTo("[깃줍 운영] 디스코드 연결 확인 실패 12/13"));
    }

    @Test
    void Resend가_MailSendException이_아닌_예외면_오류_내용은_클래스_이름_사슬이다() {
        mail.failure =
                new IllegalStateException("secret " + OPERATOR, new IllegalArgumentException(RESEND_BODY_MESSAGE));

        service().checkOnStartup();

        assertThat(alerts.sent)
                .singleElement()
                .satisfies(a -> assertThat(a.message())
                        .startsWith("Resend: 실패 — IllegalStateException ← IllegalArgumentException")
                        .doesNotContain(OPERATOR, RESEND_BODY_MESSAGE));
    }

    @Test
    void 디스코드가_OperatorAlertException이_아닌_예외면_운영자_메일에_클래스_이름_사슬만_있다() {
        alerts.sendFailure = new IllegalStateException("POST " + WEBHOOK);

        service().checkOnStartup();

        assertThat(mailsTo(OPERATOR))
                .singleElement()
                .satisfies(m -> assertThat(m.text())
                        .contains("운영 배포 직후 디스코드 웹훅 확인이 실패했습니다: IllegalStateException")
                        .doesNotContain(WEBHOOK, "discord.test"));
    }

    static Stream<RuntimeException> failures() {
        return Stream.of(
                new MailSendException(RESEND_ERROR),
                new OperatorAlertException("x", "HTTP 404"),
                new IllegalStateException("boom"),
                new NullPointerException(),
                new UnsupportedOperationException("nope"));
    }

    @ParameterizedTest
    @MethodSource("failures")
    void 가짜가_어떤_RuntimeException을_던져도_밖으로_나가지_않는다(RuntimeException failure) {
        for (int mask = 1; mask < 16; mask++) {
            mail.reset();
            alerts.reset();
            mail.failure = (mask & 1) != 0 ? failure : null;
            mail.failOperator = (mask & 2) != 0 ? failure : null;
            alerts.sendFailure = (mask & 4) != 0 ? failure : null;
            alerts.checkFailure = (mask & 8) != 0 ? failure : null;
            IntegrationCheckService service = service();

            assertThatCode(service::checkOnStartup).as("mask %d", mask).doesNotThrowAnyException();
            assertThatCode(() -> service.checkOnBatchStart(TODAY))
                    .as("mask %d", mask)
                    .doesNotThrowAnyException();
        }
    }

    @Test
    void 운영자_메일_발송이_실패해도_예외가_나가지_않는다() {
        alerts.sendFailure = new OperatorAlertException("x", "HTTP 404");
        mail.failOperator = new MailSendException(RESEND_ERROR);

        assertThatCode(() -> service().checkOnStartup()).doesNotThrowAnyException();
        assertThat(mail.attempts).containsExactly("delivered+deploy@resend.dev", OPERATOR);
    }

    @Test
    void 디스코드_알림과_운영자_메일_본문에_운영자_주소_웹훅_주소_Resend_응답_message가_없다() {
        mail.failure =
                new MailSendException(RESEND_ERROR, new IllegalStateException(RESEND_BODY_MESSAGE + " " + OPERATOR));
        service().checkOnStartup();
        service().checkOnBatchStart(TODAY);
        mail.reset();
        alerts.reset();
        alerts.sendFailure = new IllegalStateException(WEBHOOK);
        alerts.checkFailure = new IllegalStateException(WEBHOOK);
        service().checkOnStartup();
        service().checkOnBatchStart(TODAY);

        List<String> bodies = new ArrayList<>();
        bodies.addAll(alerts.history.stream().map(Alert::message).toList());
        bodies.addAll(mail.history.stream()
                .filter(m -> m.to().equals(OPERATOR))
                .map(OutgoingMail::text)
                .toList());
        assertThat(bodies).hasSize(5);
        assertThat(bodies).allSatisfy(b -> assertThat(b).doesNotContain(OPERATOR, WEBHOOK, RESEND_BODY_MESSAGE));
    }

    private List<OutgoingMail> mailsTo(String to) {
        return mail.sent.stream().filter(sentTo(to)).toList();
    }

    private static Predicate<OutgoingMail> sentTo(String to) {
        return m -> m.to().equals(to);
    }

    record Alert(AlertType type, LocalDate date, String message) {}

    static final class FakeMailSender implements MailSender {
        final List<OutgoingMail> sent = new ArrayList<>();
        final List<OutgoingMail> history = new ArrayList<>();
        final List<String> attempts = new ArrayList<>();

        @Nullable RuntimeException failure;

        @Nullable RuntimeException failOperator;

        @Override
        public MailSendResult send(OutgoingMail mail) {
            attempts.add(mail.to());
            history.add(mail);
            RuntimeException f = mail.to().equals(OPERATOR) ? failOperator : failure;
            if (f != null) {
                throw f;
            }
            sent.add(mail);
            return new MailSendResult(MESSAGE_ID);
        }

        void reset() {
            sent.clear();
            attempts.clear();
            failure = null;
            failOperator = null;
        }
    }

    static final class FakeAlerts implements OperatorAlertPort {
        final List<Alert> sent = new ArrayList<>();
        final List<Alert> history = new ArrayList<>();
        int checks;

        @Nullable RuntimeException sendFailure;

        @Nullable RuntimeException checkFailure;

        @Override
        public void sendAlert(AlertType type, LocalDate date, String message) {
            Alert alert = new Alert(type, date, message);
            sent.add(alert);
            history.add(alert);
            if (sendFailure != null) {
                throw sendFailure;
            }
        }

        @Override
        public void checkConnection() {
            checks++;
            if (checkFailure != null) {
                throw checkFailure;
            }
        }

        void reset() {
            sent.clear();
            checks = 0;
            sendFailure = null;
            checkFailure = null;
        }
    }
}
