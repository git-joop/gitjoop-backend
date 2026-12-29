package com.gitjoop.core.inquiry;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
class InquiryAlertExecutorConfiguration {

    @Bean(destroyMethod = "close")
    InquiryAlertExecutor inquiryAlertExecutor() {
        return InquiryAlertExecutor.virtualThreads();
    }
}
