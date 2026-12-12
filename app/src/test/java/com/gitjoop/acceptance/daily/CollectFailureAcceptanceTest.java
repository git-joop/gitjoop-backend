package com.gitjoop.acceptance.daily;

import static org.assertj.core.api.Assertions.assertThat;

import com.gitjoop.acceptance.support.TrendingFixtures;
import com.gitjoop.batch.schedule.DailyBatchRunner;
import com.gitjoop.core.port.AlertType;
import java.time.LocalTime;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * TE-006: F-016 수집 실패 처리, F-006(수집 실패한 날은 발송하지 않음).
 * 수집에 실패하면 다시 시도하지 않고, 그날은 분석과 발송을 하지 않으며 운영자에게 알림 메일을 1통 보낸다.
 */
class CollectFailureAcceptanceTest extends DailyAcceptanceTest {

    @Test
    @DisplayName("F-016: 네트워크 오류로 수집에 실패한 날은 재시도·분석·발송 없이 운영자 알림 1통이다")
    void networkFailureSkipsTheDayWithOneAlert() {
        givenNormalDay();
        trending.failWithNetworkError();
        data.activeSubscriber("alice@example.com");

        assertFailedDayWithOneAlert(runner(false));
    }

    @Test
    @DisplayName("F-016: 성공 조건에 맞지 않는 목록(10개 미만)도 수집 실패로 같다")
    void invalidListSkipsTheDayWithOneAlert() {
        givenNormalDay(TrendingFixtures.normal());
        trending.respondWith(TrendingFixtures.nineItems());
        data.activeSubscriber("alice@example.com");

        assertFailedDayWithOneAlert(runner(false));
    }

    @Test
    @DisplayName("F-016: 미리보기 켜진 날에도 수집 실패면 미리보기 메일이 없고 운영자 알림만 1통이다")
    void failureOnPreviewDaySendsOnlyTheAlert() {
        trending.failWithNetworkError();

        runWholeDay(runner, today());

        assertThat(status(today())).isEqualTo("COLLECT_FAILED");
        assertThat(dailyMails()).isEmpty();
        assertThat(sentAlerts())
                .singleElement()
                .satisfies(m -> assertThat(m.type()).isEqualTo(AlertType.COLLECT_FAILED));
    }

    private void assertFailedDayWithOneAlert(DailyBatchRunner app) {
        runWholeDay(app, today());
        // 같은 날 tick을 더 불러도 다시 시도하지 않는다
        tickAt(app, LocalTime.of(8, 10));
        tickAt(app, LocalTime.of(12, 0));

        assertThat(trending.calls()).isEqualTo(1);
        assertThat(status(today())).isEqualTo("COLLECT_FAILED");
        // 분석·발송 없음
        assertThat(count("select count(*) from introduction")).isZero();
        assertThat(github.calls()).isEmpty();
        assertThat(llm.requests()).isEmpty();
        assertThat(count("select count(*) from delivery")).isZero();
        assertThat(dailyMails()).isEmpty();
        // 운영자 알림 1통
        assertThat(sentAlerts()).singleElement().satisfies(m -> {
            assertThat(m.firstLine()).isEqualTo("[깃줍 운영] 수집 실패 11/25");
        });
    }
}
