package com.gitjoop.core.theme;

import com.gitjoop.core.config.GitjoopProperties;
import com.gitjoop.core.view.ThemeView;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.io.ResourceLoader;

/** 시작할 때 theme.yml을 한 번 읽는다. 값을 바꾸면 재시작해야 반영된다. */
@Configuration(proxyBeanMethods = false)
public class ThemeConfiguration {

    @Bean
    public ThemeView themeView(GitjoopProperties properties, ResourceLoader resourceLoader) {
        return ThemeLoader.load(resourceLoader.getResource(properties.theme().location()));
    }
}
