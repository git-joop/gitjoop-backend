package com.gitjoop.mail.bounce;

import com.gitjoop.core.config.GitjoopProperties;
import java.time.Clock;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;

@Configuration(proxyBeanMethods = false)
public class BounceConfiguration {

    @Bean
    @Profile("!local & !dev")
    public ResendWebhookVerifier resendWebhookVerifier(GitjoopProperties properties, Clock clock) {
        return new ResendWebhookVerifier(properties.secrets().resendWebhookSecret(), clock, true);
    }

    @Bean
    @Profile({"local", "dev"})
    public ResendWebhookVerifier localResendWebhookVerifier(GitjoopProperties properties, Clock clock) {
        return new ResendWebhookVerifier(properties.secrets().resendWebhookSecret(), clock, false);
    }
}
