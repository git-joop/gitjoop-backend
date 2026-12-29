package com.gitjoop.batch.schedule;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.gitjoop.core.inquiry.InquiryService;
import com.gitjoop.core.ops.DailyOpsStats;
import com.gitjoop.core.subscription.SubscriptionService;
import java.time.Duration;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.scheduling.config.FixedDelayTask;
import org.springframework.scheduling.config.ScheduledTask;
import org.springframework.scheduling.config.ScheduledTaskHolder;

/** BE-148 (F-059, 02-architecture.md §4.7): 1년 지난 문의를 간격마다 지우고, 실패하면 클래스 이름만 남기고 다음 번에 다시 한다. */
@ExtendWith(OutputCaptureExtension.class)
class InquiryCleanupTest {

    private final InquiryService inquiries = mock(InquiryService.class);
    private final ApplicationContextRunner context = new ApplicationContextRunner()
            .withUserConfiguration(ScheduleConfiguration.class)
            .withBean(DailyBatchRunner.class, () -> mock(DailyBatchRunner.class))
            .withBean(SubscriptionService.class, () -> mock(SubscriptionService.class))
            .withBean(InquiryService.class, () -> inquiries)
            .withBean(DailyOpsStats.class, () -> mock(DailyOpsStats.class));

    @ParameterizedTest
    @CsvSource({"'', PT1H", "gitjoop.schedule.inquiry-cleanup-interval=5m, PT5M"})
    void 간격은_기본_1시간이고_설정값으로_바꾼다(String property, Duration expected) {
        ApplicationContextRunner runner = property.isEmpty() ? context : context.withPropertyValues(property);
        runner.run(ctx -> assertThat(
                        ctx.getBeansOfType(ScheduledTaskHolder.class).values())
                .flatMap(ScheduledTaskHolder::getScheduledTasks)
                .filteredOn(task -> task.toString().equals(InquiryCleanup.class.getName() + ".cleanup"))
                .extracting(ScheduledTask::getTask)
                .singleElement()
                .isInstanceOfSatisfying(
                        FixedDelayTask.class,
                        task -> assertThat(task.getIntervalDuration()).isEqualTo(expected)));
    }

    @Test
    void 실패해도_예외가_나가지_않고_메시지와_스택_없이_클래스_이름만_남긴다(CapturedOutput output) {
        when(inquiries.deleteExpired())
                .thenThrow(new IllegalStateException("비밀내용", new IllegalArgumentException("비밀내용")));

        new InquiryCleanup(inquiries).cleanup();

        verify(inquiries).deleteExpired();
        assertThat(output.getAll())
                .contains("1년 지난 문의 정리 실패: IllegalStateException ← IllegalArgumentException")
                .doesNotContain("비밀내용")
                .doesNotContain("\tat ");
    }
}
