package com.gitjoop.batch.schedule;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.gitjoop.batch.describe.DescribeJob;
import java.time.Duration;
import java.util.concurrent.CancellationException;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.scheduling.config.CronTask;
import org.springframework.scheduling.config.ScheduledTask;
import org.springframework.scheduling.config.ScheduledTaskHolder;
import org.springframework.scheduling.support.CronTrigger;

/** BE-069: 08:30 레포 설명 작업은 기본값이면 cron {@code 0 30 8 * * *}(Asia/Seoul)로 등록되고, 스케줄을 끄면 등록되지 않는다. */
class RepoDescriptionScheduleConfigurationTest {

    private final ApplicationContextRunner context = new ApplicationContextRunner()
            .withUserConfiguration(RepoDescriptionScheduleConfiguration.class)
            .withBean(DescribeJob.class, () -> mock(DescribeJob.class));

    @Test
    void 기본값이면_08시_30분_Asia_Seoul_cron으로_등록된다() {
        context.run(ctx -> {
            assertThat(ctx).hasSingleBean(RepoDescriptionScheduler.class);
            assertThat(ctx.getBeansOfType(ScheduledTaskHolder.class).values())
                    .flatMap(ScheduledTaskHolder::getScheduledTasks)
                    .singleElement()
                    .satisfies(task -> {
                        assertThat(task.toString()).isEqualTo(RepoDescriptionScheduler.class.getName() + ".describe");
                        CronTrigger trigger = (CronTrigger) ((CronTask) task.getTask()).getTrigger();
                        assertThat(trigger.getExpression()).isEqualTo("0 30 8 * * *");
                    });
            assertThat(RepoDescriptionScheduler.class
                            .getMethod("describe")
                            .getAnnotation(Scheduled.class)
                            .zone())
                    .isEqualTo("Asia/Seoul");
        });
    }

    @Test
    void cron은_설정으로_바꿀_수_있다() {
        context.withPropertyValues("gitjoop.schedule.repo-description-cron=0 0 9 * * *")
                .run(ctx -> assertThat(
                                ctx.getBeansOfType(ScheduledTaskHolder.class).values())
                        .flatMap(ScheduledTaskHolder::getScheduledTasks)
                        .map(ScheduledTask::getTask)
                        .singleElement()
                        .satisfies(task -> assertThat(((CronTrigger) ((CronTask) task).getTrigger()).getExpression())
                                .isEqualTo("0 0 9 * * *")));
    }

    @Test
    void 스케줄을_끄면_등록되지_않는다() {
        context.withPropertyValues("gitjoop.schedule.enabled=false").run(ctx -> {
            assertThat(ctx).doesNotHaveBean(RepoDescriptionScheduler.class);
            assertThat(ctx.getBeansOfType(ScheduledTaskHolder.class).values())
                    .flatMap(ScheduledTaskHolder::getScheduledTasks)
                    .isEmpty();
        });
    }

    @Test
    void 작업이_예외로_끝나도_밖으로_내보내지_않는다() throws Exception {
        DescribeJob job = mock(DescribeJob.class);
        when(job.run()).thenThrow(new IllegalStateException("x"), new CancellationException("y"));
        RepoDescriptionScheduler scheduler = new RepoDescriptionScheduler(
                job, RepoDescriptionScheduler.FINISH_GRACE, RepoDescriptionScheduler.INTERRUPT_WAIT);

        scheduler.describe();
        scheduler.describe();

        verify(job, timeout(5000).times(2)).run();
        scheduler.destroy();
    }

    /** BE-116: 앱이 닫히면 새 레포를 시작하지 않게 표시하고 25초, 인터럽트 뒤 5초를 기다린다(합쳐 30초). */
    @Test
    void 앱이_닫히면_새_레포를_시작하지_않게_표시한다() {
        context.run(ctx -> {
            DescribeJob job = ctx.getBean(DescribeJob.class);
            verify(job, never()).stopStartingRepos();

            ctx.close();

            verify(job).stopStartingRepos();
        });
        assertThat(RepoDescriptionScheduler.FINISH_GRACE).isEqualTo(Duration.ofSeconds(25));
        assertThat(RepoDescriptionScheduler.INTERRUPT_WAIT).isEqualTo(Duration.ofSeconds(5));
    }
}
