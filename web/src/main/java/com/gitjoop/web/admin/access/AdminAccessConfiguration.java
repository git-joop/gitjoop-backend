package com.gitjoop.web.admin.access;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** 관리 포트 설정과 관리 커넥터 (F-033, {@code 02-architecture.md} §6.5). 접속 필터는 {@link AdminAccessFilter}. */
@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(AdminProperties.class)
class AdminAccessConfiguration {

    @Bean
    AdminConnector adminConnector(AdminProperties properties) {
        return new AdminConnector(properties);
    }
}
