package com.gitjoop.batch.schedule;

import com.gitjoop.core.subscription.SubscriptionService;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * {@code @Scheduled} 작업 등록 (01-backend-setup.md §3). {@code gitjoop.schedule.enabled}(기본 {@code true})가
 * {@code false}이면 이 설정 전체가 빠져 {@code @EnableScheduling}도, 작업(하루 배치 tick, 미인증 정리)도 등록되지 않는다
 * (gitjoop-docs#24). 인수 테스트는 끄고 단계·{@link DailyBatchRunner}를 직접 부른다.
 */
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
}
