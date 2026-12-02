package com.gitjoop.acceptance.daily;

import static org.assertj.core.api.Assertions.assertThat;

import com.gitjoop.batch.schedule.DailyBatchRunner;
import com.gitjoop.batch.send.Pauser;
import com.gitjoop.batch.send.SendStep;
import java.time.Duration;
import java.time.LocalTime;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.AopTestUtils;
import org.springframework.test.util.ReflectionTestUtils;

/**
 * TE-011: 인수 테스트는 발송 속도 대기(BE-020)를 실제로 기다리지 않는다 (gitjoop-docs#86).
 * 앱의 발송 단계와 테스트가 직접 만드는 발송 단계({@link #sendStepWith}) 모두 기록만 하는 {@code RecordingPauser}를 쓰고,
 * {@link Pauser#system()}({@link Thread#sleep})은 쓰지 않는다.
 */
class SendPauseAcceptanceTest extends DailyAcceptanceTest {

    @Test
    @DisplayName("TE-011: 앱의 발송 단계는 기다리지 않고 기록만 하는 대기 도구를 쓴다 (Pauser.system() 아님)")
    void appSendStepUsesRecordingPauser() {
        assertThat(pauserOf(sendStep)).isSameAs(pauser).isNotSameAs(Pauser.system());
    }

    @Test
    @DisplayName("TE-011: 테스트가 직접 만드는 발송 단계(sendStepWith)도 같은 기록용 대기 도구를 쓴다")
    void sendStepWithUsesRecordingPauser() {
        assertThat(pauserOf(sendStepWith(mailSender))).isSameAs(pauser);
    }

    @Test
    @DisplayName("TE-011: 구독자 3명에게 보내면 발송 간격 대기 2번이 기록만 되고 실제로 기다리지 않는다")
    void sendIntervalIsRecordedNotSlept() {
        givenNormalDay();
        data.activeSubscriber("alice@example.com");
        data.activeSubscriber("bob@example.com");
        data.activeSubscriber("carol@example.com");
        DailyBatchRunner app = runner(false);

        tickAt(app, LocalTime.of(5, 0));
        tickAt(app, LocalTime.of(8, 0));

        assertThat(dailyMails()).hasSize(3);
        Duration interval = Duration.ofSeconds(1).dividedBy(defaultSendSetting("DEFAULT_MAX_PER_SECOND"));
        assertThat(pauser.pauses()).containsExactly(interval, interval);
    }

    private static Object pauserOf(SendStep step) {
        Object target = AopTestUtils.getUltimateTargetObject(step);
        return ReflectionTestUtils.getField(target, "pauser");
    }
}
