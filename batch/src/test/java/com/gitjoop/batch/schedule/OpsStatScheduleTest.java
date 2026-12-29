package com.gitjoop.batch.schedule;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.verify;

import com.gitjoop.core.inquiry.InquiryService;
import com.gitjoop.core.ops.DailyOpsStats;
import com.gitjoop.core.subscription.SubscriptionService;
import java.time.Duration;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.scheduling.config.FixedDelayTask;
import org.springframework.scheduling.config.ScheduledTask;
import org.springframework.scheduling.config.ScheduledTaskHolder;

/** BE-149 (F-061): 앱이 뜬 직후와 그 뒤 간격마다 오늘 운영 숫자 행을 다시 쓴다. */
class OpsStatScheduleTest {

    private final ApplicationContextRunner context = new ApplicationContextRunner()
            .withUserConfiguration(ScheduleConfiguration.class)
            .withBean(DailyBatchRunner.class, () -> mock(DailyBatchRunner.class))
            .withBean(SubscriptionService.class, () -> mock(SubscriptionService.class))
            .withBean(InquiryService.class, () -> mock(InquiryService.class))
            .withBean(DailyOpsStats.class, () -> mock(DailyOpsStats.class));

    @Test
    void 앱이_뜬_직후에_한_번_쓰고_간격의_기본값은_10분이다() {
        context.run(ctx -> {
            verify(ctx.getBean(DailyOpsStats.class), timeout(5000)).refreshToday();
            assertThat(interval(ctx.getBeansOfType(ScheduledTaskHolder.class).values()))
                    .isEqualTo(Duration.ofMinutes(10));
        });
    }

    @Test
    void 간격은_설정값으로_바꾼다() {
        context.withPropertyValues("gitjoop.schedule.ops-stat-interval=3m")
                .run(ctx -> assertThat(interval(
                                ctx.getBeansOfType(ScheduledTaskHolder.class).values()))
                        .isEqualTo(Duration.ofMinutes(3)));
    }

    private static Duration interval(Iterable<ScheduledTaskHolder> holders) {
        for (ScheduledTaskHolder holder : holders) {
            for (ScheduledTask task : holder.getScheduledTasks()) {
                if (task.toString().equals(OpsStatSchedule.class.getName() + ".refresh")) {
                    return ((FixedDelayTask) task.getTask()).getIntervalDuration();
                }
            }
        }
        throw new AssertionError("운영 숫자 작업이 등록되지 않음");
    }
}
