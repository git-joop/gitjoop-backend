package com.gitjoop.core.site;

import com.gitjoop.core.config.GitjoopProperties;
import com.gitjoop.core.view.SiteView;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
public class SiteViewConfiguration {

    @Bean
    public SiteView siteView(GitjoopProperties properties) {
        GitjoopProperties.Site site = properties.site();
        return new SiteView(site.name(), properties.publicBaseUrl(), site.contact(), site.mailProcessor());
    }
}
