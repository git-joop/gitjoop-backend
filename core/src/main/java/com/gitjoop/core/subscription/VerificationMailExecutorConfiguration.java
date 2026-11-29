package com.gitjoop.core.subscription;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.task.SimpleAsyncTaskExecutor;

/** 인증 메일 기본 실행기: 작업마다 가상 스레드 1개 (BE-014). */
@Configuration(proxyBeanMethods = false)
class VerificationMailExecutorConfiguration {

    @Bean
    VerificationMailExecutor verificationMailExecutor() {
        SimpleAsyncTaskExecutor executor = new SimpleAsyncTaskExecutor("verification-mail-");
        executor.setVirtualThreads(true);
        return new VerificationMailExecutor(executor);
    }
}
