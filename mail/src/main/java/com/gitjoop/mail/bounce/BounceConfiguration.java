package com.gitjoop.mail.bounce;

import com.gitjoop.core.config.GitjoopProperties;
import java.time.Clock;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;

/**
 * 웹훅 서명 검증 빈 (01-backend-setup.md §6.2).
 * local·dev가 아닌 프로필은 만들어질 때 비밀값을 검증해 비어 있으면 앱이 시작되지 않는다.
 * local·dev는 비밀값 없이 뜨고, 비밀값이 비어 있으면 모든 웹훅 요청을 거절한다(401) (01-backend-setup.md §11.1).
 */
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
