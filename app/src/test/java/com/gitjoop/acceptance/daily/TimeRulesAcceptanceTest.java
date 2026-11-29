package com.gitjoop.acceptance.daily;

import static org.assertj.core.api.Assertions.assertThat;

import com.gitjoop.batch.schedule.DailyBatchRunner;
import com.gitjoop.batch.send.SendStep;
import com.gitjoop.core.run.DailyRunStatus;
import com.gitjoop.mail.send.MailSendResult;
import com.gitjoop.mail.send.MailSender;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.concurrent.CancellationException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * TE-006: DEC-11 시각 규칙 (02-architecture.md §2.2·§2.3).
 * 05:00·08:00 시작은 5분까지 허용하고, 놓치면 그날은 늦게 실행하지 않고 건너뛰며 운영자에게 알린다.
 * 발송 도중 서버가 멈추면 남은 구독자에게는 그날 보내지 않고 운영자에게 알린다.
 */
class TimeRulesAcceptanceTest extends DailyAcceptanceTest {

    @AfterEach
    void clearInterruptFlag() {
        Thread.interrupted(); // 발송 중단 흉내가 남긴 인터럽트 표시를 지운다
    }

    // ── 수집 놓침 ───────────────────────────────────────────────

    @Test
    @DisplayName("DEC-11: 05:04에 처음 tick이 와도 수집을 시작해 정상 발송한다 (5분 허용)")
    void collectStartsWithinGrace() {
        givenNormalDay();
        data.activeSubscriber("alice@example.com");
        DailyBatchRunner app = runner(false);

        tickAt(app, LocalTime.of(5, 4, 59));
        tickAt(app, LocalTime.of(8, 0));

        assertThat(trending.calls()).isEqualTo(1);
        assertThat(status(today())).isEqualTo("SENT");
        assertThat(dailyMailsTo("alice@example.com")).hasSize(1);
        assertThat(alertMails()).isEmpty();
    }

    @Test
    @DisplayName("DEC-11 수집 놓침: 05:05까지 수집을 시작하지 못하면 늦게 수집하지 않고 MISSED + 운영자 알림 1통, 발송 없음")
    void collectMissed() {
        givenNormalDay();
        data.activeSubscriber("alice@example.com");
        DailyBatchRunner app = runner(false);

        // 앱이 05:05 이후에야 켜짐
        app.recoverInterruptedSend();
        tickAt(app, LocalTime.of(5, 5));
        tickAt(app, LocalTime.of(6, 0));
        tickAt(app, LocalTime.of(8, 0));
        tickAt(app, LocalTime.of(8, 5));

        assertThat(status(today())).isEqualTo("MISSED");
        assertThat(trending.calls()).isZero();
        assertThat(dailyMails()).isEmpty();
        assertThat(alertMails()).singleElement().satisfies(m -> {
            assertThat(m.mail().to()).isEqualTo(OPERATOR);
            assertThat(m.mail().subject()).isEqualTo("[깃줍 운영] 수집 놓침 11/25");
        });
    }

    // ── 발송 놓침 ───────────────────────────────────────────────

    @Test
    @DisplayName("DEC-11: READY인 날 08:04에 처음 tick이 와도 발송한다 (5분 허용)")
    void sendStartsWithinGrace() {
        givenNormalDay();
        data.activeSubscriber("alice@example.com");
        DailyBatchRunner app = runner(false);

        tickAt(app, LocalTime.of(5, 0));
        tickAt(app, LocalTime.of(8, 4, 59));

        assertThat(status(today())).isEqualTo("SENT");
        assertThat(dailyMailsTo("alice@example.com")).hasSize(1);
        assertThat(alertMails()).isEmpty();
    }

    @Test
    @DisplayName("DEC-11 발송 놓침: READY인 채 08:05까지 발송을 시작하지 못하면 늦게 보내지 않고 SEND_MISSED + 운영자 알림 1통")
    void sendMissedWhenReady() {
        givenNormalDay();
        data.activeSubscriber("alice@example.com");
        DailyBatchRunner app = runner(false);

        tickAt(app, LocalTime.of(5, 0));
        assertThat(status(today())).isEqualTo("READY");
        // 08:00~08:04에 앱이 꺼져 있다가 08:05에 다시 켜짐
        app.recoverInterruptedSend();
        tickAt(app, LocalTime.of(8, 5));
        tickAt(app, LocalTime.of(8, 6));
        tickAt(app, LocalTime.of(9, 0));

        assertThat(status(today())).isEqualTo("SEND_MISSED");
        assertThat(count("select count(*) from delivery")).isZero();
        assertThat(dailyMails()).isEmpty();
        assertThat(alertMails()).singleElement().satisfies(m -> {
            assertThat(m.mail().to()).isEqualTo(OPERATOR);
            assertThat(m.mail().subject()).isEqualTo("[깃줍 운영] 발송 놓침 11/25");
        });
    }

    @Test
    @DisplayName("DEC-11 발송 놓침: 수집 도중 멈춘 날(COLLECTING)도 08:05에 SEND_MISSED + 알림 1통이고 늦게 수집하지 않는다")
    void sendMissedWhenStuckInCollecting() {
        givenNormalDay();
        data.activeSubscriber("alice@example.com");
        data.run(today(), DailyRunStatus.COLLECTING); // 05:00에 행을 만든 뒤 수집 중 앱이 꺼짐
        DailyBatchRunner app = runner(false);

        app.recoverInterruptedSend();
        tickAt(app, LocalTime.of(8, 5));
        tickAt(app, LocalTime.of(8, 10));

        assertThat(status(today())).isEqualTo("SEND_MISSED");
        assertThat(trending.calls()).isZero();
        assertThat(dailyMails()).isEmpty();
        assertThat(alertMails()).singleElement()
                .satisfies(m -> assertThat(m.mail().subject()).isEqualTo("[깃줍 운영] 발송 놓침 11/25"));
    }

    // ── 중간 단계 재시작 ─────────────────────────────────────────

    @Test
    @DisplayName("DEC-11: 수집에 성공한 날은 분석 도중 앱이 멈춰도 다시 시작하면 멈춘 단계부터 이어서 발송한다")
    void resumesFromInterruptedStage() {
        givenNormalDay();
        data.activeSubscriber("alice@example.com");
        DailyBatchRunner stopsWhileAnalyzing = runner(runId -> {
            throw new CancellationException("앱 종료 흉내 (acceptance)");
        }, prepareStepWithPreview(false), sendStep);

        tickAt(stopsWhileAnalyzing, LocalTime.of(5, 0));
        assertThat(status(today())).isEqualTo("ANALYZING");

        DailyBatchRunner restarted = runner(false);
        restarted.recoverInterruptedSend();
        tickAt(restarted, LocalTime.of(5, 30));
        tickAt(restarted, LocalTime.of(8, 0));

        assertThat(status(today())).isEqualTo("SENT");
        assertThat(trending.calls()).isEqualTo(1);
        assertThat(dailyMailsTo("alice@example.com")).hasSize(1);
        assertThat(alertMails()).isEmpty();
    }

    // ── 발송 중 재시작 ───────────────────────────────────────────

    @Test
    @DisplayName("DEC-11 발송 중 재시작: 발송 도중 앱이 멈추면 다시 시작한 뒤 남은 구독자에게 보내지 않고 SENT(중단) + 운영자 알림 1통")
    void restartDuringSend() {
        givenNormalDay();
        data.activeSubscriber("alice@example.com");
        data.activeSubscriber("bob@example.com");
        data.activeSubscriber("carol@example.com");
        // 첫 1통을 보낸 직후 앱 종료(작업 스레드 인터럽트)를 흉내 내는 발송 단계
        AtomicInteger delivered = new AtomicInteger();
        MailSender stopsAfterFirst = mail -> {
            MailSendResult result = mailSender.send(mail);
            if (delivered.incrementAndGet() == 1) {
                Thread.currentThread().interrupt();
            }
            return result;
        };
        SendStep interruptedSend = sendStepWith(stopsAfterFirst);
        DailyBatchRunner stopsWhileSending = runner(false, interruptedSend);

        tickAt(stopsWhileSending, LocalTime.of(5, 0));
        tickAt(stopsWhileSending, LocalTime.of(8, 0));
        Thread.interrupted();

        assertThat(status(today())).isEqualTo("SENDING");
        assertThat(dailyMails()).hasSize(1);
        assertThat(count("select count(*) from delivery where status = 'PENDING'")).isEqualTo(2);

        // 다시 시작한 앱 (발송은 정상 단계)
        DailyBatchRunner restarted = runner(false);
        clock.set(today(), LocalTime.of(8, 1));
        restarted.recoverInterruptedSend();
        tickAt(restarted, LocalTime.of(8, 2));
        tickAt(restarted, LocalTime.of(8, 5));
        restarted.runDay(today());

        assertThat(status(today())).isEqualTo("SENT");
        assertThat(runRow(today())).containsEntry("send_interrupted", true);
        assertThat(runRow(today()).get("sent_at")).isNotNull();
        assertThat(dailyMails()).as("남은 구독자에게는 그날 보내지 않는다").hasSize(1);
        assertThat(count("select count(*) from delivery where status = 'PENDING'")).isEqualTo(2);
        assertThat(alertMails()).singleElement().satisfies(m -> {
            assertThat(m.mail().to()).isEqualTo(OPERATOR);
            assertThat(m.mail().subject()).isEqualTo("[깃줍 운영] 발송 중단 11/25");
        });

        // 다음 날은 모두에게 정상 발송
        mailSender.reset();
        runWholeDay(restarted, today().plusDays(1));
        assertThat(dailyMails()).hasSize(3);
        assertThat(alertMails()).isEmpty();
    }

    @Test
    @DisplayName("DEC-11 발송 중단(§2.3): 발송 단계가 일반 예외로 끝나면 다시 보내지 않고 바로 SENT(중단) + 운영자 알림 1통")
    void sendStepFailureFinishesAsInterrupted() {
        givenNormalDay();
        data.activeSubscriber("alice@example.com");
        data.activeSubscriber("bob@example.com");
        AtomicInteger sendCalls = new AtomicInteger();
        SendStep broken = runId -> {
            sendCalls.incrementAndGet();
            throw new IllegalStateException("발송 단계 깨짐");
        };
        DailyBatchRunner app = runner(false, broken);

        tickAt(app, LocalTime.of(5, 0));
        tickAt(app, LocalTime.of(8, 0));

        assertThat(status(today())).isEqualTo("SENT");
        assertThat(runRow(today())).containsEntry("send_interrupted", true);
        assertThat(runRow(today()).get("sent_at")).isNotNull();

        // 같은 날 tick·재시작·관리용 명령으로도 발송 단계를 다시 부르지 않는다
        tickAt(app, LocalTime.of(8, 1));
        app.recoverInterruptedSend();
        tickAt(app, LocalTime.of(8, 5));
        app.runDay(today());

        assertThat(sendCalls).hasValue(1);
        assertThat(dailyMails()).isEmpty();
        assertThat(alertMails()).singleElement().satisfies(m -> {
            assertThat(m.mail().to()).isEqualTo(OPERATOR);
            assertThat(m.mail().subject()).isEqualTo("[깃줍 운영] 발송 중단 11/25");
        });
    }

    @Test
    @DisplayName("DEC-11 발송 중 재시작: 어제 발송 중에 멈춘 앱을 다음 날 시작해도 어제 행을 중단으로 끝내고 알림 1통, 오늘은 정상 발송")
    void yesterdaysSendingRowIsFinishedOnNextDayStart() {
        givenNormalDay();
        data.activeSubscriber("alice@example.com");
        LocalDate day = today();
        LocalDate yesterday = day.minusDays(1);
        AtomicBoolean first = new AtomicBoolean(true);
        MailSender stopsAfterFirst = mail -> {
            MailSendResult result = mailSender.send(mail);
            if (first.getAndSet(false)) {
                Thread.currentThread().interrupt();
            }
            return result;
        };
        data.activeSubscriber("bob@example.com");
        DailyBatchRunner stopsWhileSending = runner(false, sendStepWith(stopsAfterFirst));
        tickAt(stopsWhileSending, yesterday, LocalTime.of(5, 0));
        tickAt(stopsWhileSending, yesterday, LocalTime.of(8, 0));
        Thread.interrupted();
        assertThat(status(yesterday)).isEqualTo("SENDING");
        mailSender.reset();

        // 다음 날 04:30에 앱 시작
        DailyBatchRunner restarted = runner(false);
        clock.set(day, LocalTime.of(4, 30));
        restarted.recoverInterruptedSend();
        runWholeDay(restarted, day);

        assertThat(status(yesterday)).isEqualTo("SENT");
        assertThat(runRow(yesterday)).containsEntry("send_interrupted", true);
        assertThat(alertMails()).singleElement()
                .satisfies(m -> assertThat(m.mail().subject()).isEqualTo("[깃줍 운영] 발송 중단 11/24"));
        assertThat(status(day)).isEqualTo("SENT");
        assertThat(runRow(day)).containsEntry("send_interrupted", false);
        assertThat(dailyMailsTo("alice@example.com")).hasSize(1);
        assertThat(dailyMailsTo("bob@example.com")).hasSize(1);
    }
}
