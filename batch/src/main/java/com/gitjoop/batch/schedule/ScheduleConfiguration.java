package com.gitjoop.batch.schedule;

import com.gitjoop.core.inquiry.InquiryService;
import com.gitjoop.core.ops.DailyOpsStats;
import com.gitjoop.core.subscription.SubscriptionService;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

@Configuration(proxyBeanMethods = false)
@EnableScheduling
@ConditionalOnBooleanProperty(name = "gitjoop.schedule.enabled", matchIfMissing = true)
public class ScheduleConfiguration {

    @Bean
    DailyBatchScheduler dailyBatchScheduler(DailyBatchRunner runner) {
        return new DailyBatchScheduler(runner);
    }

    @Bean
    PendingSubscriptionCleanup pendingSubscriptionCleanup(SubscriptionService subscriptions) {
        return new PendingSubscriptionCleanup(subscriptions);
    }

    @Bean
    InquiryCleanup inquiryCleanup(InquiryService inquiries) {
        return new InquiryCleanup(inquiries);
    }

    @Bean
    OpsStatSchedule opsStatSchedule(DailyOpsStats opsStats) {
        return new OpsStatSchedule(opsStats);
    }
}
