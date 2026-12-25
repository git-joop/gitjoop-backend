package com.gitjoop.batch.schedule;

import com.gitjoop.batch.describe.DescribeJob;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

@Configuration(proxyBeanMethods = false)
@EnableScheduling
@ConditionalOnBooleanProperty(name = "gitjoop.schedule.enabled", matchIfMissing = true)
public class RepoDescriptionScheduleConfiguration {

    @Bean
    RepoDescriptionScheduler repoDescriptionScheduler(DescribeJob job) {
        return new RepoDescriptionScheduler(
                job, RepoDescriptionScheduler.FINISH_GRACE, RepoDescriptionScheduler.INTERRUPT_WAIT);
    }
}
