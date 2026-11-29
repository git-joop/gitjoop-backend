package com.gitjoop.mail.send;

import com.gitjoop.core.config.GitjoopProperties;
import java.nio.file.Path;
import java.time.Clock;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.web.client.RestClient;

/**
 * {@link MailSender} 구현 고르기: {@code local} 프로필은 파일 저장, 그 밖에는 Resend (01-backend-setup.md §5.2, §8).
 */
@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(MailSendProperties.class)
public class MailSendConfiguration {

    @Bean
    @Profile("local")
    public MailSender fileMailSender(MailSendProperties properties, Clock clock) {
        return new FileMailSender(Path.of(properties.outboxDir()), clock);
    }

    @Bean
    @Profile("!local")
    public MailSender resendMailSender(ObjectProvider<RestClient.Builder> builders,
                                       GitjoopProperties gitjoop, MailSendProperties properties) {
        // 받은 빌더를 바꾸지 않도록 복제해 Resend 전용 타임아웃을 넣는다 (전역 spring.http.clients.* 대신)
        RestClient.Builder builder = builders.getIfAvailable(RestClient::builder).clone()
                .requestFactory(ResendMailSender.requestFactory());
        return new ResendMailSender(builder, gitjoop.secrets().resendApiKey(), properties.resendBaseUrl());
    }
}
