package com.gitjoop.web.admin.access;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(AdminProperties.class)
class AdminAccessConfiguration {

    @Bean
    AdminConnector adminConnector(AdminProperties properties) {
        return new AdminConnector(properties);
    }
}
