package com.gitjoop.batch.schedule;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

import com.gitjoop.core.inquiry.InquiryService;
import com.gitjoop.core.ops.DailyOpsStats;
import com.gitjoop.core.subscription.SubscriptionService;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.scheduling.config.ScheduledTask;
import org.springframework.scheduling.config.ScheduledTaskHolder;

/** BE-012 수용 기준: {@code gitjoop.schedule.enabled=false}면 {@code @Scheduled} 작업이 하나도 등록되지 않고, 기본값이면 등록된다. */
class ScheduleConfigurationTest {

    private final ApplicationContextRunner context = new ApplicationContextRunner()
            .withUserConfiguration(ScheduleConfiguration.class)
            .withBean(DailyBatchRunner.class, () -> mock(DailyBatchRunner.class))
            .withBean(SubscriptionService.class, () -> mock(SubscriptionService.class))
            .withBean(InquiryService.class, () -> mock(InquiryService.class))
            .withBean(DailyOpsStats.class, () -> mock(DailyOpsStats.class));

    @Test
    void 기본값이면_tick과_미인증_정리와_문의_정리와_운영_숫자_기록이_등록된다() {
        context.run(ctx -> {
            assertThat(ctx)
                    .hasSingleBean(DailyBatchScheduler.class)
                    .hasSingleBean(PendingSubscriptionCleanup.class)
                    .hasSingleBean(InquiryCleanup.class)
                    .hasSingleBean(OpsStatSchedule.class);
            assertThat(ctx.getBeansOfType(ScheduledTaskHolder.class).values())
                    .flatMap(ScheduledTaskHolder::getScheduledTasks)
                    .map(ScheduledTask::toString)
                    .containsExactlyInAnyOrder(
                            DailyBatchScheduler.class.getName() + ".tick",
                            PendingSubscriptionCleanup.class.getName() + ".cleanup",
                            InquiryCleanup.class.getName() + ".cleanup",
                            OpsStatSchedule.class.getName() + ".refresh");
        });
    }

    @Test
    void true로_켜면_등록된다() {
        context.withPropertyValues("gitjoop.schedule.enabled=true")
                .run(ctx -> assertThat(
                                ctx.getBeansOfType(ScheduledTaskHolder.class).values())
                        .flatMap(ScheduledTaskHolder::getScheduledTasks)
                        .hasSize(4));
    }

    @Test
    void false로_끄면_Scheduled_작업이_하나도_등록되지_않는다() {
        context.withPropertyValues("gitjoop.schedule.enabled=false").run(ctx -> {
            assertThat(ctx)
                    .doesNotHaveBean(DailyBatchScheduler.class)
                    .doesNotHaveBean(PendingSubscriptionCleanup.class)
                    .doesNotHaveBean(InquiryCleanup.class)
                    .doesNotHaveBean(OpsStatSchedule.class);
            assertThat(ctx.getBeansOfType(ScheduledTaskHolder.class).values())
                    .flatMap(ScheduledTaskHolder::getScheduledTasks)
                    .isEmpty();
        });
    }
}
