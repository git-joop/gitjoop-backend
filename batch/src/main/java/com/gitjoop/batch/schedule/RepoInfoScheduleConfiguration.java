package com.gitjoop.batch.schedule;

import com.gitjoop.batch.repoinfo.RepoInfoRefresher;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

@Configuration(proxyBeanMethods = false)
@EnableScheduling
@ConditionalOnBooleanProperty(name = "gitjoop.schedule.enabled", matchIfMissing = true)
public class RepoInfoScheduleConfiguration {

    @Bean
    RepoInfoScheduler repoInfoScheduler(RepoInfoRefresher refresher) {
        return new RepoInfoScheduler(refresher);
    }
}
