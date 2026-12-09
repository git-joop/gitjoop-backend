package com.gitjoop.batch.admin;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
class AdminBatchExecutorConfiguration {

    @Bean(destroyMethod = "close")
    AdminBatchExecutor adminBatchExecutor() {
        return AdminBatchExecutor.platformThread();
    }
}
