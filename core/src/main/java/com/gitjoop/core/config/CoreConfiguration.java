package com.gitjoop.core.config;

import com.gitjoop.core.view.SiteView;
import java.time.Clock;
import java.time.ZoneId;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(GitjoopProperties.class)
public class CoreConfiguration {

    /** 모든 날짜·시각 계산의 기준 시간대 (01-backend-setup.md §3). */
    public static final ZoneId ZONE = ZoneId.of("Asia/Seoul");

    /** 현재 시각은 이 빈에서만 읽는다. 테스트는 고정 Clock으로 바꾼다. */
    @Bean
    public Clock clock() {
        return Clock.system(ZONE);
    }

    @Bean
    public SiteView siteView(GitjoopProperties properties) {
        GitjoopProperties.Site site = properties.site();
        return new SiteView(site.name(), properties.publicBaseUrl(), site.contact(), site.mailProcessor());
    }
}
