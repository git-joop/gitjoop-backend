package com.gitjoop.acceptance.integrationcheck;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import com.gitjoop.acceptance.support.RecordingMailSender.SentMail;
import com.gitjoop.batch.schedule.DailyBatchRunner;
import com.gitjoop.core.port.AlertType;
import com.gitjoop.web.admin.access.AdminProperties;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;

/**
 * TE-016 F-045: 고정 시계의 05:00 tick(하루 배치 시작) 때 외부 연동 확인. tick은 앱의 {@link DailyBatchRunner}를 직접 부른다
 * (인수 테스트는 스케줄러가 꺼져 있음). 미리보기 모드(기본값)라 08:00 발송은 운영자 주소로 1통이다.
 */
class BatchStartCheckAcceptanceTest extends IntegrationCheckAcceptanceTest {

    private static final String SUBSCRIBER = "alice@example.com";
    private static final String SITE_SUBJECT_PREFIX = "[깃줍] ";

    @Autowired
    private DailyBatchRunner runner;

    @Autowired
    private AdminProperties adminProperties;

    private void tickAt(LocalTime time) {
        clock.set(clock.today(), time);
        runner.tick();
    }

    private List<SentMail> dailyMails() {
        return mailSender.sent().stream()
                .filter(m -> m.mail().subject().startsWith(SITE_SUBJECT_PREFIX))
                .toList();
    }

    /** 05:00 tick 뒤 그날 수집·분석이 끝났고, 08:00 tick에서 발송까지 간다. */
    private void assertDayGoesOnToSend() {
        assertThat(status(clock.today())).as("05:00 tick에서 수집·분석까지").isEqualTo("READY");
        assertThat(trending.calls()).isEqualTo(1);
        assertThat(llm.requests()).isNotEmpty();

        tickAt(LocalTime.of(8, 0));

        assertThat(status(clock.today())).as("08:00 발송").isEqualTo("SENT");
        assertThat(dailyMails())
                .singleElement()
                .satisfies(m -> assertThat(m.mail().to()).isEqualTo(OPERATOR));
        assertThat(testMailAttempts()).as("08:00 tick에서는 다시 확인하지 않는다").containsExactly(BATCH_TEST_ADDRESS);
    }

    @Test
    @DisplayName("F-045: Resend·디스코드가 둘 다 정상이면 디스코드 메시지가 0통이다")
    void bothOkSendsNoAlert() {
        givenNormalDay();
        data.activeSubscriber(SUBSCRIBER);

        tickAt(LocalTime.of(5, 0));

        assertThat(operatorAlerts.sent()).isEmpty();
        assertThat(operatorAlerts.connectionChecks()).isEqualTo(1);
        assertThat(testMailAttempts()).containsExactly(BATCH_TEST_ADDRESS);
        assertThat(mailSender.sentTo(OPERATOR)).isEmpty();
        assertThat(mailSender.sentTo(SUBSCRIBER)).isEmpty();
        assertDayGoesOnToSend();
        assertThat(operatorAlerts.sent()).isEmpty();
    }

    @Test
    @DisplayName("F-045: Resend가 실패하면 디스코드로 \"Resend 연결 확인 실패\" 1통이고, 수집·분석과 08:00 발송은 그대로 간다")
    void resendFailureAlertsDiscordAndDayGoesOn() {
        givenNormalDay();
        data.activeSubscriber(SUBSCRIBER);
        mailSender.failFor(BATCH_TEST_ADDRESS, RESEND_ERROR);

        tickAt(LocalTime.of(5, 0));

        assertThat(operatorAlerts.sent()).singleElement().satisfies(a -> {
            assertThat(a.type()).isEqualTo(AlertType.RESEND_CHECK_FAILED);
            assertThat(a.firstLine()).isEqualTo("[깃줍 운영] Resend 연결 확인 실패 11/25");
            assertThat(a.message()).contains(RESEND_ERROR);
        });
        assertThat(mailSender.sentTo(OPERATOR)).isEmpty();
        assertDayGoesOnToSend();
        assertThat(operatorAlerts.sent()).hasSize(1);
        assertThat(mailSender.sentTo(SUBSCRIBER)).isEmpty();
    }

    @Test
    @DisplayName("F-045: 디스코드가 실패하면 운영자 주소로 \"디스코드 연결 확인 실패\" 메일 1통이고, 수집·분석과 08:00 발송은 그대로 간다")
    void discordFailureMailsOperatorAndDayGoesOn() {
        givenNormalDay();
        data.activeSubscriber(SUBSCRIBER);
        operatorAlerts.failAll();

        tickAt(LocalTime.of(5, 0));

        assertThat(operatorAlerts.sent()).isEmpty();
        assertThat(operatorAlerts.connectionChecks()).isEqualTo(1);
        assertThat(mailSender.sentTo(OPERATOR)).singleElement().satisfies(m -> {
            assertThat(m.mail().subject()).isEqualTo("[깃줍 운영] 디스코드 연결 확인 실패 11/25");
            assertThat(m.mail().text()).contains("05:00 배치 시작 때 디스코드 웹훅 확인이 실패했습니다");
        });
        assertDayGoesOnToSend();
        assertThat(mailSender.sentTo(OPERATOR))
                .extracting(m -> m.mail().subject())
                .filteredOn(subject -> subject.contains("디스코드 연결 확인 실패"))
                .hasSize(1);
        assertThat(mailSender.sentTo(SUBSCRIBER)).isEmpty();
    }

    @Test
    @DisplayName("F-045: 관리 페이지 배치 실행(F-037)에서는 확인하지 않는다 (테스트 발송 0통, 디스코드 확인 0번)")
    void adminBatchDoesNotCheck() throws Exception {
        givenNormalDay();
        data.activeSubscriber(SUBSCRIBER);
        LocalDate yesterday = clock.today().minusDays(1);
        String host = "localhost:" + adminProperties.port();

        int status = mvc.perform(post("/admin/batch")
                        .with(request -> {
                            request.setLocalPort(adminProperties.port());
                            request.setServerPort(adminProperties.port());
                            request.setServerName("localhost");
                            return request;
                        })
                        .header(HttpHeaders.HOST, host)
                        .header(HttpHeaders.ORIGIN, "http://" + host)
                        .param("date", yesterday.toString()))
                .andReturn()
                .getResponse()
                .getStatus();

        assertThat(status).isEqualTo(303);
        assertThat(status(yesterday)).as("관리 배치 실행은 끝까지 돈다").isEqualTo("SENT");
        assertThat(testMailAttempts()).isEmpty();
        assertThat(operatorAlerts.connectionChecks()).isZero();
        assertThat(operatorAlerts.sent()).isEmpty();
    }
}
