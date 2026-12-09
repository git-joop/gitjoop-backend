package com.gitjoop.core.subscription;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
class VerificationMailExecutorConfiguration {

    @Bean(destroyMethod = "close")
    VerificationMailExecutor verificationMailExecutor() {
        return VerificationMailExecutor.virtualThreads();
    }
}
