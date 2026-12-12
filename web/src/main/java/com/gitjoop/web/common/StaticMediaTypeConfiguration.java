package com.gitjoop.web.common;

import java.util.Map;
import org.springframework.beans.factory.config.BeanPostProcessor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.MediaType;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;
import org.springframework.web.servlet.handler.AbstractUrlHandlerMapping;
import org.springframework.web.servlet.resource.ResourceHttpRequestHandler;

@Configuration(proxyBeanMethods = false)
class StaticMediaTypeConfiguration implements WebMvcConfigurer {

    static final Map<String, MediaType> MEDIA_TYPES =
            Map.of("webmanifest", MediaType.parseMediaType("application/manifest+json"));

    @Bean
    static BeanPostProcessor staticResourceMediaTypes() {
        return new BeanPostProcessor() {
            @Override
            public Object postProcessAfterInitialization(Object bean, String beanName) {
                if (bean instanceof AbstractUrlHandlerMapping mapping) {
                    mapping.getHandlerMap().values().stream()
                            .filter(ResourceHttpRequestHandler.class::isInstance)
                            .map(ResourceHttpRequestHandler.class::cast)
                            .forEach(handler -> handler.setMediaTypes(MEDIA_TYPES));
                }
                return bean;
            }
        };
    }
}
