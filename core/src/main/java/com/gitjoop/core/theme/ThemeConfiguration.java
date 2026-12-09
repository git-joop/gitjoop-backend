package com.gitjoop.core.theme;

import com.gitjoop.core.config.GitjoopProperties;
import com.gitjoop.core.view.ThemeView;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.io.ResourceLoader;

@Configuration(proxyBeanMethods = false)
public class ThemeConfiguration {

    @Bean
    public ThemeView themeView(GitjoopProperties properties, ResourceLoader resourceLoader) {
        return ThemeLoader.load(resourceLoader.getResource(properties.theme().location()));
    }
}
