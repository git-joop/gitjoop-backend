package com.gitjoop.mail.send;

import com.gitjoop.core.config.GitjoopProperties;
import com.gitjoop.core.config.RunEnvironment;
import java.nio.file.Path;
import java.time.Clock;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.core.env.Environment;
import org.springframework.web.client.RestClient;

@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(MailSendProperties.class)
public class MailSendConfiguration {

    @Bean
    @Profile({"local", "dev"})
    public MailSender fileMailSender(
            MailSendProperties properties, Clock clock, GitjoopProperties gitjoop, Environment environment) {
        if (RunEnvironment.of(environment) == RunEnvironment.DEVELOPMENT) {
            rejectResendApiKey(gitjoop.secrets().resendApiKey());
        }
        return new FileMailSender(Path.of(properties.outboxDir()), clock);
    }

    static void rejectResendApiKey(String resendApiKey) {
        if (resendApiKey != null && !resendApiKey.isBlank()) {
            throw new IllegalStateException(
                    "dev 프로필에는 RESEND_API_KEY를 넣지 않습니다 (DEC-28). 개발 설정(dev.env)에서 RESEND_API_KEY를 지우세요.");
        }
    }

    @Bean
    @Profile("!local & !dev")
    public MailSender resendMailSender(
            ObjectProvider<RestClient.Builder> builders, GitjoopProperties gitjoop, MailSendProperties properties) {
        RestClient.Builder builder =
                builders.getIfAvailable(RestClient::builder).clone().requestFactory(ResendMailSender.requestFactory());
        return new ResendMailSender(builder, gitjoop.secrets().resendApiKey(), properties.resendBaseUrl());
    }
}
