package com.gitjoop.core.subscription;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * 인증 메일 기본 실행기: 작업마다 가상 스레드 1개 (BE-014).
 * 앱 종료 때 {@link VerificationMailExecutor#close()}로 진행 중인 발송을 최대 10초 기다린다 (BE-021).
 */
@Configuration(proxyBeanMethods = false)
class VerificationMailExecutorConfiguration {

    @Bean(destroyMethod = "close")
    VerificationMailExecutor verificationMailExecutor() {
        return VerificationMailExecutor.virtualThreads();
    }
}
