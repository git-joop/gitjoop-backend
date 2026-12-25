package com.gitjoop.batch.schedule;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.gitjoop.batch.repoinfo.RepoInfoRefresher;
import java.time.Duration;
import java.util.concurrent.CancellationException;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.scheduling.config.CronTask;
import org.springframework.scheduling.config.ScheduledTask;
import org.springframework.scheduling.config.ScheduledTaskHolder;
import org.springframework.scheduling.support.CronTrigger;

/** BE-067: 03:30 레포 정보 갱신 작업은 기본값이면 cron {@code 0 30 3 * * *}(Asia/Seoul)로 등록되고, 스케줄을 끄면 등록되지 않는다. */
class RepoInfoScheduleConfigurationTest {

    private final ApplicationContextRunner context = new ApplicationContextRunner()
            .withUserConfiguration(RepoInfoScheduleConfiguration.class)
            .withBean(RepoInfoRefresher.class, () -> mock(RepoInfoRefresher.class));

    @Test
    void 기본값이면_03시_30분_Asia_Seoul_cron으로_등록된다() {
        context.run(ctx -> {
            assertThat(ctx).hasSingleBean(RepoInfoScheduler.class);
            assertThat(ctx.getBeansOfType(ScheduledTaskHolder.class).values())
                    .flatMap(ScheduledTaskHolder::getScheduledTasks)
                    .singleElement()
                    .satisfies(task -> {
                        assertThat(task.toString()).isEqualTo(RepoInfoScheduler.class.getName() + ".refresh");
                        CronTrigger trigger = (CronTrigger) ((CronTask) task.getTask()).getTrigger();
                        assertThat(trigger.getExpression()).isEqualTo("0 30 3 * * *");
                        assertThat(trigger.toString()).contains("0 30 3 * * *");
                    });
        });
    }

    @Test
    void cron은_설정으로_바꿀_수_있다() {
        context.withPropertyValues("gitjoop.schedule.repo-info-cron=0 0 4 * * *")
                .run(ctx -> assertThat(
                                ctx.getBeansOfType(ScheduledTaskHolder.class).values())
                        .flatMap(ScheduledTaskHolder::getScheduledTasks)
                        .map(ScheduledTask::getTask)
                        .singleElement()
                        .satisfies(task -> assertThat(((CronTrigger) ((CronTask) task).getTrigger()).getExpression())
                                .isEqualTo("0 0 4 * * *")));
    }

    @Test
    void 스케줄을_끄면_등록되지_않는다() {
        context.withPropertyValues("gitjoop.schedule.enabled=false").run(ctx -> {
            assertThat(ctx).doesNotHaveBean(RepoInfoScheduler.class);
            assertThat(ctx.getBeansOfType(ScheduledTaskHolder.class).values())
                    .flatMap(ScheduledTaskHolder::getScheduledTasks)
                    .isEmpty();
        });
    }

    @Test
    void 갱신이_예외로_끝나도_작업은_예외를_밖으로_내보내지_않는다() throws Exception {
        RepoInfoRefresher refresher = mock(RepoInfoRefresher.class);
        when(refresher.refresh()).thenThrow(new IllegalStateException("x"), new CancellationException("y"));
        RepoInfoScheduler scheduler = new RepoInfoScheduler(refresher);

        scheduler.refresh();
        scheduler.refresh();

        verify(refresher, Mockito.timeout(5000).times(2)).refresh();
        scheduler.destroy();
        assertThat(RepoInfoScheduler.INTERRUPT_WAIT).isEqualTo(Duration.ofSeconds(30));
    }
}
