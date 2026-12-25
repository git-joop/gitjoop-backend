package com.gitjoop.acceptance.daily;

import static org.assertj.core.api.Assertions.assertThat;

import com.gitjoop.acceptance.support.RecordingOperatorAlerts.Alert;
import com.gitjoop.batch.schedule.DailyBatchRunner;
import com.gitjoop.batch.send.SendStep;
import com.gitjoop.core.port.AlertType;
import com.gitjoop.mail.send.MailSendException;
import com.gitjoop.mail.send.MailSendResult;
import com.gitjoop.mail.send.MailSender;
import java.time.LocalTime;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * TE-033: 멈춘 {@code SENDING}의 발송 끝내기 (02-architecture.md §2.3, DEC-11).
 * 같은 {@link DailyBatchRunner}로 이어서 tick을 불러, 앱을 다시 켜지 않아도 끝나는지 본다.
 */
class SendFinishAcceptanceTest extends SendResultAcceptanceSupport {

    @AfterEach
    void restore() {
        Thread.interrupted();
        allowFinish();
    }

    /** 하루를 {@code SENT}로 바꾸는 갱신이 DB 오류가 되게 한다. */
    private void failFinish() {
        jdbc.execute("alter table daily_run add constraint test_finish_fails check (status <> 'SENT') not valid");
    }

    private void allowFinish() {
        jdbc.execute("alter table daily_run drop constraint if exists test_finish_fails");
    }

    @Test
    @DisplayName("F-006·DEC-11: 메일이 모두 나간 뒤 끝내기만 실패한 날은 앱을 다시 켜지 않아도 다음 tick 뒤 아카이브에 나오고 알림이 없다")
    void allSentDayIsFinishedByTheNextTick() throws Exception {
        givenNormalDay();
        List<String> emails = subscribers(3);
        DailyBatchRunner app = runner(false);
        tickAt(app, FIVE);
        failFinish();
        tickAt(app, EIGHT);
        assertThat(status(today())).isEqualTo("SENDING");
        assertThat(deliveries(today())).extracting(DeliveryRow::status).containsExactly("SENT", "SENT", "SENT");
        assertNotInArchive(today());
        allowFinish();

        tickAt(app, LocalTime.of(8, 1));

        assertFinishedNormally(today());
        assertInArchive(today());
        assertThat(attemptedRecipients()).containsExactlyElementsOf(emails);
        assertThat(sentAlerts()).isEmpty();
    }

    @Test
    @DisplayName("F-006·DEC-11: 발송 단계가 예외로 끝났어도 발송 행이 모두 보냄·실패면 다음 tick 뒤 아카이브에 나오고 발송 중단 알림이 없다")
    void allRowsDoneDayIsNotInterrupted() throws Exception {
        givenNormalDay();
        List<String> emails = subscribers(3);
        mailSender.failFor(emails.get(1));
        SendStep breaksAtTheEnd = runId -> {
            sendStep.run(runId);
            throw new IllegalStateException("발송 단계가 끝에서 깨짐");
        };
        DailyBatchRunner app = runner(false, breaksAtTheEnd);
        tickAt(app, FIVE);
        failFinish();
        tickAt(app, EIGHT);
        assertThat(status(today())).isEqualTo("SENDING");
        assertThat(deliveries(today())).extracting(DeliveryRow::status).containsExactly("SENT", "FAILED", "SENT");
        assertNotInArchive(today());
        allowFinish();

        tickAt(app, LocalTime.of(8, 1));

        assertFinishedNormally(today());
        assertInArchive(today());
        assertThat(attemptedRecipients()).containsExactlyElementsOf(emails);
        assertThat(onlyAlert().type()).isEqualTo(AlertType.SEND_FAILED);
    }

    @Test
    @DisplayName("DEC-11: 보내지 못한 행이 남은 날은 tick 뒤 발송 중단 알림 1통에 네 가지 수가 있고, 남은 구독자에게 메일이 가지 않는다")
    void unfinishedRowsAreReportedOnceAndNeverSent() throws Exception {
        givenNormalDay();
        List<String> emails = subscribers(10);
        List<String> failing = emails.subList(3, 7);
        failing.forEach(mailSender::failFor);
        String unknown = emails.get(7);
        // 메일은 나갔는데 응답을 받기 전에 작업 스레드가 인터럽트된다.
        MailSender interruptedAtUnknown = mail -> {
            MailSendResult result = mailSender.send(mail);
            if (mail.to().equals(unknown)) {
                Thread.currentThread().interrupt();
                throw new MailSendException("응답을 받지 못함");
            }
            return result;
        };
        DailyBatchRunner app = runner(false, sendStepWith(interruptedAtUnknown));
        tickAt(app, FIVE);
        tickAt(app, EIGHT);
        assertThat(Thread.interrupted()).isTrue();
        assertThat(status(today())).isEqualTo("SENDING");
        List<DeliveryRow> stopped = deliveries(today());
        assertThat(stopped)
                .extracting(DeliveryRow::status)
                .containsExactly(
                        "SENT", "SENT", "SENT", "FAILED", "FAILED", "FAILED", "FAILED", "SENDING", "PENDING",
                        "PENDING");
        assertThat(sentAlerts()).isEmpty();

        tickAt(app, LocalTime.of(8, 1));

        assertThat(runRow(today())).containsEntry("status", "SENT").containsEntry("send_interrupted", true);
        assertInArchive(today());
        Alert alert = onlyAlert();
        assertThat(alert.type()).isEqualTo(AlertType.SEND_INTERRUPTED);
        assertThat(alert.firstLine()).isEqualTo("[깃줍 운영] 발송 중단 11/25");
        assertThat(alert.message())
                .isEqualTo("발송이 끝까지 진행되지 못했습니다(앱 종료 또는 오류). 보냄 3통, 실패 4통, 결과를 모름 1통, 보내지 않음 2통."
                        + " 남은 구독자에게는 그날 보내지 않습니다.\n\n구독자 " + idsOf(failing) + ": " + DAILY_FAILURE);
        assertNoAddress(alert, emails);

        tryEveryWayToSendAgain(app, today());

        assertThat(attemptedRecipients()).containsExactlyElementsOf(emails.subList(0, 8));
        assertThat(deliveries(today())).isEqualTo(stopped);
        assertThat(sentAlerts()).hasSize(1);
    }
}
