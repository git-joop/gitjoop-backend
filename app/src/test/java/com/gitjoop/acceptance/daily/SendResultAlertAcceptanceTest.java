package com.gitjoop.acceptance.daily;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import com.gitjoop.acceptance.support.RecordingOperatorAlerts.Alert;
import com.gitjoop.batch.schedule.DailyBatchRunner;
import com.gitjoop.batch.send.SendStep;
import com.gitjoop.core.delivery.SendQuota;
import com.gitjoop.core.port.AlertType;
import com.gitjoop.core.port.OperatorAlertPort;
import com.gitjoop.mail.send.MailSender;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.http.MediaType;

/**
 * TE-033: 정기 메일 발송이 끝난 뒤의 운영자 알림. F-055 발송 실패 알림, F-056 메일 한도 초과.
 * 실패한 메일의 예외 메시지에는 받는 주소가 들어 있어({@code RecordingMailSender}), 주소가 새면 알림에 나타난다.
 */
class SendResultAlertAcceptanceTest extends SendResultAcceptanceSupport {

    private static final String QUOTA_LAST_LINE = "\n못 보낸 메일은 다시 보내지 않고, 다음 날은 평소대로 시도합니다. Resend 요금제를 확인해 주세요.";

    @AfterEach
    void allowSentRecords() {
        jdbc.execute("alter table delivery drop constraint if exists test_sent_fails");
    }

    // ── F-055 발송 실패 ──────────────────────────────────────────

    @Test
    @DisplayName("F-055: 구독자 3명 중 1명이 실패하면 발송 실패 알림 1통에 날짜·보낸 수 2·실패 수 1·그 구독자 번호와 이유가 있고, 이메일 주소는 없다")
    void oneFailureSendsOneAlertWithoutAddresses() {
        givenNormalDay();
        List<String> emails = subscribers(3);
        mailSender.failFor(emails.get(1));
        DailyBatchRunner app = runner(false);

        runWholeDay(app, today());

        assertFinishedNormally(today());
        Alert alert = onlyAlert();
        assertThat(alert.type()).isEqualTo(AlertType.SEND_FAILED);
        assertThat(alert.date()).isEqualTo(today());
        assertThat(alert.firstLine()).isEqualTo("[깃줍 운영] 발송 실패 11/25");
        assertThat(alert.message()).isEqualTo("보냄 2통, 실패 1통.\n\n구독자 " + idOf(emails.get(1)) + ": " + DAILY_FAILURE);
        assertNoAddress(alert, emails);
    }

    @Test
    @DisplayName("F-055: 실패가 없는 날은 모두에게 보낸 뒤에도 알림이 없다")
    void noFailureNoAlert() {
        givenNormalDay();
        List<String> emails = subscribers(3);

        runWholeDay(runner(false), today());

        assertFinishedNormally(today());
        assertThat(deliveries(today())).extracting(DeliveryRow::status).containsExactly("SENT", "SENT", "SENT");
        assertThat(attemptedRecipients()).containsExactlyElementsOf(emails);
        assertThat(sentAlerts()).isEmpty();
    }

    @Test
    @DisplayName("F-055·DEC-15: 21명이 실패하면 알림에 번호 20개와 `외 1명`, DB에 이유 21행이 있고, 그중 1명이 수신 거부하면 그 행만 지워진다")
    void twentyOneFailuresAreShortenedInAlertButKeptInDatabase() throws Exception {
        givenNormalDay();
        List<String> emails = subscribers(21);
        emails.forEach(mailSender::failFor);

        runWholeDay(runner(false), today());

        assertFinishedNormally(today());
        Alert alert = onlyAlert();
        assertThat(alert.type()).isEqualTo(AlertType.SEND_FAILED);
        assertThat(alert.message())
                .isEqualTo("보냄 0통, 실패 21통.\n\n구독자 " + idsOf(emails.subList(0, 20)) + ": " + DAILY_FAILURE + "\n외 1명");
        assertNoAddress(alert, emails);
        assertThat(deliveries(today()))
                .containsExactlyElementsOf(emails.stream()
                        .map(email -> new DeliveryRow(email, "FAILED", DAILY_FAILURE, null))
                        .toList());

        String leaving = emails.get(4);
        String token =
                jdbc.queryForObject("select unsubscribe_token from subscriber where email = ?", String.class, leaving);
        int response = mvc.perform(post("/unsubscribe/one-click?token={token}", token)
                        .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                        .content("List-Unsubscribe=One-Click"))
                .andReturn()
                .getResponse()
                .getStatus();

        assertThat(response).isEqualTo(200);
        assertThat(deliveries(today()))
                .containsExactlyElementsOf(emails.stream()
                        .filter(email -> !email.equals(leaving))
                        .map(email -> new DeliveryRow(email, "FAILED", DAILY_FAILURE, null))
                        .toList());
    }

    @Test
    @DisplayName("F-055·F-007: 미리보기 메일이 실패하면 알림에 `운영자`라고 적히고 운영자 주소는 없다")
    void previewFailureSaysOperatorWithoutAddress() {
        givenNormalDay();
        List<String> emails = subscribers(1);
        mailSender.failFor(OPERATOR);

        runWholeDay(runner(true), today());

        assertFinishedNormally(today());
        assertThat(attemptedRecipients()).containsExactly(OPERATOR);
        Alert alert = onlyAlert();
        assertThat(alert.type()).isEqualTo(AlertType.SEND_FAILED);
        assertThat(alert.message()).isEqualTo("보냄 0통, 실패 1통.\n\n운영자: " + PREVIEW_FAILURE);
        assertNoAddress(alert, emails);
    }

    @Test
    @DisplayName("F-055: 디스코드 보내기가 실패해도 그날은 SENT이고 발송 행이 그대로이며 알림을 다시 보내지 않는다")
    void discordFailureDoesNotChangeTheResult() {
        givenNormalDay();
        List<String> emails = subscribers(3);
        mailSender.failFor(emails.get(1));
        DailyBatchRunner app = runner(false);
        tickAt(app, FIVE);
        operatorAlerts.failAll();

        tickAt(app, EIGHT);

        List<DeliveryRow> expected = List.of(
                new DeliveryRow(emails.get(0), "SENT", null, "fake-1"),
                new DeliveryRow(emails.get(1), "FAILED", DAILY_FAILURE, null),
                new DeliveryRow(emails.get(2), "SENT", null, "fake-2"));
        assertFinishedNormally(today());
        assertThat(onlyAlert().type()).isEqualTo(AlertType.SEND_FAILED);
        assertThat(deliveries(today())).isEqualTo(expected);

        tryEveryWayToSendAgain(app, today());

        assertFinishedNormally(today());
        assertThat(sentAlerts()).hasSize(1);
        assertThat(deliveries(today())).isEqualTo(expected);
        assertThat(attemptedRecipients()).containsExactlyElementsOf(emails);
    }

    @Test
    @DisplayName("F-055·F-061: 발송 실패 알림은 하루 운영 숫자를 적기 전에 간다. 숫자 기록이 늦어져도 알림은 늦지 않는다")
    void alertGoesOutBeforeTheFailureCountIsRecorded() {
        givenNormalDay();
        List<String> emails = subscribers(3);
        mailSender.failFor(emails.get(1));
        String recorded = "select coalesce(sum(send_failures), 0) from daily_ops_stat";
        List<Integer> recordedAtAlert = new ArrayList<>();
        alerts = new OperatorAlertPort() {
            @Override
            public void sendAlert(AlertType type, LocalDate date, String message) {
                recordedAtAlert.add(count(recorded));
                operatorAlerts.sendAlert(type, date, message);
            }

            @Override
            public void checkConnection() {
                operatorAlerts.checkConnection();
            }
        };

        runWholeDay(runner(false), today());

        assertThat(onlyAlert().type()).isEqualTo(AlertType.SEND_FAILED);
        assertThat(recordedAtAlert).as("알림을 보낼 때 적혀 있던 실패 수").containsExactly(0);
        assertThat(count(recorded)).as("끝난 뒤 적힌 실패 수").isEqualTo(1);
    }

    // ── F-056 메일 한도 초과 ───────────────────────────────────────

    @ParameterizedTest(name = "{1} 한도")
    @CsvSource({"DAILY,하루", "MONTHLY,한 달"})
    @DisplayName("F-056: 한도를 넘으면 이후 발송 요청이 0번이고 못 보낸 구독자의 이유가 모두 한도 문구이며, 메일 한도 초과 알림 1통만 간다")
    void quotaStopsSendingAndAlertsOnce(SendQuota quota, String label) {
        givenNormalDay();
        List<String> emails = subscribers(5);
        mailSender.exceedQuotaFrom(emails.get(2), quota);

        runWholeDay(runner(false), today());

        assertFinishedNormally(today());
        String reason = label + " 발송 한도를 넘어 보내지 않았습니다.";
        assertThat(deliveries(today()))
                .containsExactly(
                        new DeliveryRow(emails.get(0), "SENT", null, "fake-1"),
                        new DeliveryRow(emails.get(1), "SENT", null, "fake-2"),
                        new DeliveryRow(emails.get(2), "FAILED", reason, null),
                        new DeliveryRow(emails.get(3), "FAILED", reason, null),
                        new DeliveryRow(emails.get(4), "FAILED", reason, null));
        assertThat(attemptedRecipients())
                .as("한도를 넘은 메일도 다시 보내지 않고, 그 뒤 요청도 없다")
                .containsExactlyElementsOf(emails.subList(0, 3));
        Alert alert = onlyAlert();
        assertThat(alert.type()).isEqualTo(AlertType.MAIL_QUOTA_EXCEEDED);
        assertThat(alert.firstLine()).isEqualTo("[깃줍 운영] 메일 한도 초과 11/25");
        assertThat(alert.message())
                .isEqualTo("Resend의 " + label + " 발송 한도를 넘어 남은 발송을 멈췄습니다. 보냄 2통, 한도 때문에 못 보냄 3통." + QUOTA_LAST_LINE);
        assertNoAddress(alert, emails);
    }

    @ParameterizedTest(name = "{1} 한도")
    @CsvSource({"DAILY,하루", "MONTHLY,한 달"})
    @DisplayName("F-056: 한도 전에 다른 이유로 실패한 구독자는 메일 한도 초과 알림에 번호와 이유가 적히고, 발송 실패 알림은 따로 없다")
    void earlierFailureIsListedInTheQuotaAlert(SendQuota quota, String label) {
        givenNormalDay();
        List<String> emails = subscribers(5);
        mailSender.failFor(emails.get(1));
        mailSender.exceedQuotaFrom(emails.get(3), quota);

        runWholeDay(runner(false), today());

        assertFinishedNormally(today());
        assertThat(deliveries(today()).get(1)).isEqualTo(new DeliveryRow(emails.get(1), "FAILED", DAILY_FAILURE, null));
        Alert alert = onlyAlert();
        assertThat(alert.type()).isEqualTo(AlertType.MAIL_QUOTA_EXCEEDED);
        assertThat(alert.message())
                .isEqualTo("Resend의 " + label
                        + " 발송 한도를 넘어 남은 발송을 멈췄습니다. 보냄 2통, 한도 때문에 못 보냄 2통. 다른 이유로 실패 1통.\n\n구독자 "
                        + idOf(emails.get(1)) + ": " + DAILY_FAILURE + QUOTA_LAST_LINE);
        assertNoAddress(alert, emails);
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource({"DAILY", "MONTHLY"})
    @DisplayName("F-056·F-006: 한도로 멈춘 날은 공개 아카이브에 나오고 한도가 풀려도 같은 날 다시 보내지 않으며, 다음 날은 모두에게 다시 시도한다")
    void quotaDayIsArchivedNotResentAndNextDayTriesEveryone(SendQuota quota) throws Exception {
        givenNormalDay();
        List<String> emails = subscribers(4);
        mailSender.exceedQuotaFrom(emails.get(1), quota);
        LocalDate day1 = today();
        LocalDate day2 = day1.plusDays(1);
        DailyBatchRunner app = runner(false);
        tickAt(app, day1, FIVE);
        tickAt(app, day1, EIGHT);
        assertFinishedNormally(day1);
        assertInArchive(day1);
        List<DeliveryRow> stopped = deliveries(day1);
        assertThat(stopped).extracting(DeliveryRow::status).containsExactly("SENT", "FAILED", "FAILED", "FAILED");
        mailSender.restoreQuota();

        tryEveryWayToSendAgain(app, day1);

        assertFinishedNormally(day1);
        assertThat(attemptedRecipients()).containsExactlyElementsOf(emails.subList(0, 2));
        assertThat(deliveries(day1)).isEqualTo(stopped);
        assertThat(onlyAlert().type()).isEqualTo(AlertType.MAIL_QUOTA_EXCEEDED);

        mailSender.reset();
        operatorAlerts.reset();
        runWholeDay(app, day2);

        assertFinishedNormally(day2);
        assertThat(attemptedRecipients()).containsExactlyElementsOf(emails);
        assertThat(deliveries(day2))
                .extracting(DeliveryRow::status)
                .containsOnly("SENT")
                .hasSize(4);
        assertThat(deliveries(day1)).isEqualTo(stopped);
        assertThat(sentAlerts()).isEmpty();
    }

    @Test
    @DisplayName("F-056: 보냄 기록을 아직 저장하지 못한 구독자는 뒤에서 한도를 넘어도 한도 실패로 바뀌지 않고 보냄으로 남는다")
    void unsavedSentRowIsNotTurnedIntoQuotaFailure() {
        givenNormalDay();
        List<String> emails = subscribers(3);
        mailSender.exceedQuotaFrom(emails.get(1), SendQuota.DAILY);
        // 첫 구독자의 보냄 기록은 둘째 메일을 보낼 때까지 DB 오류로 실패한다.
        jdbc.execute("alter table delivery add constraint test_sent_fails check (status <> 'SENT') not valid");
        List<String> firstRowAtSecondMail = new ArrayList<>();
        MailSender recovers = mail -> {
            if (mail.to().equals(emails.get(1))) {
                firstRowAtSecondMail.add(deliveries(today()).getFirst().status());
                allowSentRecords();
            }
            return mailSender.send(mail);
        };
        SendStep send = sendStepWith(recovers);

        runWholeDay(runner(false, send), today());

        assertThat(firstRowAtSecondMail).as("보냄 기록이 실패한 채 한도를 넘는다").containsExactly("SENDING");
        assertFinishedNormally(today());
        String reason = SendQuota.DAILY.failureReason();
        assertThat(deliveries(today()))
                .containsExactly(
                        new DeliveryRow(emails.get(0), "SENT", null, "fake-1"),
                        new DeliveryRow(emails.get(1), "FAILED", reason, null),
                        new DeliveryRow(emails.get(2), "FAILED", reason, null));
        assertThat(onlyAlert().message()).contains("보냄 1통, 한도 때문에 못 보냄 2통.");
    }
}
