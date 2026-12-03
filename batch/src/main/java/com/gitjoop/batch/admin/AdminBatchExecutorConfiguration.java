package com.gitjoop.batch.admin;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** 관리 배치 실행 기본 실행기: 플랫폼 스레드 1개 ({@link AdminBatchExecutor}). 앱 종료 때 인터럽트하고 최대 30초 기다린다. */
@Configuration(proxyBeanMethods = false)
class AdminBatchExecutorConfiguration {

    @Bean(destroyMethod = "close")
    AdminBatchExecutor adminBatchExecutor() {
        return AdminBatchExecutor.platformThread();
    }
}
