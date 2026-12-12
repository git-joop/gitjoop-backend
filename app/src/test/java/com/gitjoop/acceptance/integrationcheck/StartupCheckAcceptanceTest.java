package com.gitjoop.acceptance.integrationcheck;

import static org.assertj.core.api.Assertions.assertThat;

import com.gitjoop.acceptance.support.RecordingMailSender.SentMail;
import com.gitjoop.core.port.AlertType;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.ConfigurableApplicationContext;

/**
 * TE-016 F-044: 운영 앱이 뜰 때(배포 직후) 외부 연동 확인.
 *
 * <p>처음 뜬 결과는 {@link StartupRecord}로 본다. 실패 경우는 가짜를 실패로 바꾼 뒤 앱이 다시 뜬 것처럼
 * {@link ApplicationReadyEvent}를 다시 낸다(운영 앱의 재시작도 같은 이벤트로 확인한다, 01-backend-setup.md §5.5).
 */
class StartupCheckAcceptanceTest extends IntegrationCheckAcceptanceTest {

    @Autowired
    private StartupRecord startup;

    @Autowired
    private ConfigurableApplicationContext context;

    private void appReady() {
        context.publishEvent(new ApplicationReadyEvent(new SpringApplication(), new String[0], context, Duration.ZERO));
    }

    private void givenSubscribers() {
        data.activeSubscriber("alice@example.com");
        data.activeSubscriber("bob@example.com");
    }

    private static void assertOnlyTestAndOperatorAddresses(List<String> recipients) {
        assertThat(recipients)
                .allSatisfy(to -> assertThat(to)
                        .satisfiesAnyOf(
                                t -> assertThat(t).endsWith("@resend.dev"),
                                t -> assertThat(t).isEqualTo(OPERATOR)))
                .doesNotContain("alice@example.com", "bob@example.com");
    }

    @Test
    @DisplayName("F-044: 운영 앱이 뜨면 디스코드에 \"운영 배포 완료\" 1통이 오고 Resend 결과와 디스코드 결과가 들어 있다")
    void startupSendsDeployDone() {
        assertThat(startup.alerts()).singleElement().satisfies(a -> {
            assertThat(a.type()).isEqualTo(AlertType.DEPLOY_DONE);
            assertThat(a.firstLine()).isEqualTo("[깃줍 운영] 운영 배포 완료 11/25");
            assertThat(a.message()).isEqualTo("Resend: 정상 (메시지 ID fake-1)\n디스코드: 정상");
        });
        assertThat(startup.mails()).singleElement().satisfies(m -> {
            assertThat(m.mail().to()).isEqualTo(DEPLOY_TEST_ADDRESS);
            assertThat(m.mail().subject()).isEqualTo("[깃줍 운영] Resend 연결 확인");
        });
    }

    @Test
    @DisplayName("F-044: 다시 떠도 정상이면 \"운영 배포 완료\" 1통, 테스트 메일 1통이고 구독자에게는 0통")
    void restartSendsDeployDoneAgain() {
        givenSubscribers();

        appReady();

        assertThat(operatorAlerts.sent()).singleElement().satisfies(a -> {
            assertThat(a.type()).isEqualTo(AlertType.DEPLOY_DONE);
            assertThat(a.message()).contains("Resend: 정상").contains("디스코드: 정상");
        });
        assertThat(mailSender.sent()).extracting(m -> m.mail().to()).containsExactly(DEPLOY_TEST_ADDRESS);
    }

    @Test
    @DisplayName("F-044: Resend 확인이 실패하면 \"운영 배포 완료\"에 실패와 Resend 오류 내용(HTTP 상태 + 오류 이름)이 들어간다")
    void resendFailureIsInDeployDone() {
        givenSubscribers();
        mailSender.failFor(DEPLOY_TEST_ADDRESS, RESEND_ERROR);

        appReady();

        assertThat(operatorAlerts.sent()).singleElement().satisfies(a -> {
            assertThat(a.type()).isEqualTo(AlertType.DEPLOY_DONE);
            assertThat(a.message()).isEqualTo("Resend: 실패 — " + RESEND_ERROR + "\n디스코드: 정상");
            assertThat(a.message()).contains("HTTP 403 validation_error");
        });
        assertThat(mailSender.attempts()).extracting(m -> m.to()).containsExactly(DEPLOY_TEST_ADDRESS);
        assertThat(mailSender.sent()).isEmpty();
    }

    @Test
    @DisplayName("F-044: 디스코드 확인이 실패하면 운영자 주소로 \"디스코드 연결 확인 실패\" 메일 1통, 구독자에게는 0통")
    void discordFailureMailsOperator() {
        givenSubscribers();
        operatorAlerts.failAll();

        appReady();

        assertThat(operatorAlerts.sent()).extracting(a -> a.type()).containsExactly(AlertType.DEPLOY_DONE);
        List<SentMail> toOperator = mailSender.sentTo(OPERATOR);
        assertThat(toOperator).singleElement().satisfies(m -> {
            assertThat(m.mail().subject()).isEqualTo("[깃줍 운영] 디스코드 연결 확인 실패 11/25");
            assertThat(m.mail().text()).contains("운영 배포 직후 디스코드 웹훅 확인이 실패했습니다");
        });
        assertThat(mailSender.sent()).extracting(m -> m.mail().to()).containsExactly(DEPLOY_TEST_ADDRESS, OPERATOR);
        assertOnlyTestAndOperatorAddresses(
                mailSender.attempts().stream().map(m -> m.to()).toList());
    }

    @Test
    @DisplayName("F-044: 확인 때문에 나간 메일의 받는 주소는 @resend.dev 테스트 주소와 운영자 주소뿐이다 (정상·Resend 실패·디스코드 실패·둘 다 실패)")
    void checkMailsGoOnlyToTestAndOperator() {
        givenSubscribers();
        List<Runnable> cases = List.of(
                () -> {}, () -> mailSender.failFor(DEPLOY_TEST_ADDRESS, RESEND_ERROR), operatorAlerts::failAll, () -> {
                    mailSender.failFor(DEPLOY_TEST_ADDRESS, RESEND_ERROR);
                    operatorAlerts.failAll();
                });
        List<String> recipients =
                new ArrayList<>(startup.mails().stream().map(m -> m.mail().to()).toList());

        for (Runnable given : cases) {
            mailSender.reset();
            operatorAlerts.reset();
            given.run();
            appReady();
            recipients.addAll(mailSender.attempts().stream().map(m -> m.to()).toList());
        }

        assertThat(recipients).contains(DEPLOY_TEST_ADDRESS, OPERATOR);
        assertOnlyTestAndOperatorAddresses(recipients);
    }
}
