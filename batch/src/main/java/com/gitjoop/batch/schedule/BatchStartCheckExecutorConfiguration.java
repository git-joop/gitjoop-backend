package com.gitjoop.batch.schedule;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
class BatchStartCheckExecutorConfiguration {

    @Bean(destroyMethod = "close")
    BatchStartCheckExecutor batchStartCheckExecutor() {
        return BatchStartCheckExecutor.platformThread();
    }
}
