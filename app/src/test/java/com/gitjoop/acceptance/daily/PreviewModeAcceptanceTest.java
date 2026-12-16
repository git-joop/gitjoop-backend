package com.gitjoop.acceptance.daily;

import static org.assertj.core.api.Assertions.assertThat;

import com.gitjoop.acceptance.support.TrendingFixtures;
import com.gitjoop.batch.schedule.DailyBatchRunner;
import java.time.LocalDate;
import java.time.LocalTime;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * TE-006: F-007 미리보기 모드 (DEC-12).
 * 설정값이 켜져 있으면 운영자 주소로만 보내고, 끄면 다음 발송부터 구독자에게 보낸다. 값은 메일 준비(05:00대)에 그날 것으로 고정된다.
 *
 * <p>설정 변경 + 재시작은 미리보기 값만 바꾼 runner({@link #runner(boolean)})로 흉내 낸다.
 */
class PreviewModeAcceptanceTest extends DailyAcceptanceTest {

    @Test
    @DisplayName("F-007: 미리보기 켜짐(기본값) → 운영자에게만 1통, 끄고 다음 날 → 구독자에게만 간다")
    void previewOnThenOffNextDay() {
        givenNormalDay();
        data.activeSubscriber("alice@example.com");
        data.activeSubscriber("bob@example.com");
        assertThat(properties.mail().previewMode()).as("기본값은 미리보기 켜짐").isTrue();
        LocalDate day1 = today();
        LocalDate day2 = day1.plusDays(1);

        runWholeDay(runner, day1);

        assertThat(status(day1)).isEqualTo("SENT");
        assertThat(runRow(day1)).containsEntry("preview", true);
        assertThat(dailyMails()).singleElement().satisfies(m -> {
            assertThat(m.mail().to()).isEqualTo(OPERATOR);
            assertThat(m.mail().subject()).isEqualTo("[깃줍] 11/25 오늘 주운 레포 10개");
        });
        assertThat(count("select count(*) from delivery where recipient_kind = 'OPERATOR'"))
                .isEqualTo(1);
        assertThat(count("select count(*) from delivery where recipient_kind = 'SUBSCRIBER'"))
                .isZero();

        // 설정을 끄고 다시 시작한 앱으로 다음 날
        mailSender.reset();
        DailyBatchRunner previewOff = runner(false);
        previewOff.recoverInterruptedSend();
        // 둘째 날은 첫날과 겹치지 않는 탑10(겹치면 계속 있는 레포만 남아 제목이 바뀜, BE-081)
        givenNormalDay(TrendingFixtures.items(TrendingFixtures.NORMAL_SIZE, "next"));
        runWholeDay(previewOff, day2);

        assertThat(runRow(day2)).containsEntry("preview", false);
        assertThat(dailyMailsTo("alice@example.com"))
                .singleElement()
                .satisfies(m -> assertThat(m.mail().subject()).isEqualTo("[깃줍] 11/26 오늘 주운 레포 10개"));
        assertThat(dailyMailsTo("bob@example.com")).hasSize(1);
        assertThat(dailyMailsTo(OPERATOR)).isEmpty();
        assertThat(sentAlerts()).isEmpty();
    }

    @Test
    @DisplayName("F-007: 미리보기 날에 배치를 다시 돌려도 운영자에게 1통이다")
    void previewDayRunTwiceSendsOperatorOnce() {
        givenNormalDay();

        runWholeDay(runner, today());
        runner.recoverInterruptedSend();
        runner.runDay(today());
        runWholeDay(runner, today());

        assertThat(dailyMailsTo(OPERATOR)).hasSize(1);
    }

    @Test
    @DisplayName("F-007·DEC-12: 메일 준비 뒤(READY)에 설정을 끄고 재시작해도 그날은 미리보기(운영자만)로 간다")
    void previewIsFixedAtPreparation() {
        givenNormalDay();
        data.activeSubscriber("alice@example.com");

        tickAt(runner, LocalTime.of(5, 0)); // 미리보기 켜진 앱이 메일 준비까지
        assertThat(status(today())).isEqualTo("READY");

        DailyBatchRunner previewOff = runner(false); // 설정을 끄고 재시작
        previewOff.recoverInterruptedSend();
        tickAt(previewOff, LocalTime.of(8, 0));

        assertThat(status(today())).isEqualTo("SENT");
        assertThat(dailyMails())
                .singleElement()
                .satisfies(m -> assertThat(m.mail().to()).isEqualTo(OPERATOR));
        assertThat(dailyMailsTo("alice@example.com")).isEmpty();

        // 다음 날부터 구독자에게
        mailSender.reset();
        runWholeDay(previewOff, today().plusDays(1));
        assertThat(dailyMailsTo("alice@example.com")).hasSize(1);
        assertThat(dailyMailsTo(OPERATOR)).isEmpty();
    }
}
