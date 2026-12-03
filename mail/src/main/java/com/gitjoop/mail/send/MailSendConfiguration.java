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

/**
 * {@link MailSender} 구현 고르기: {@code local}·{@code dev} 프로필은 파일 저장, 그 밖에는 Resend
 * (01-backend-setup.md §5.2, §8, §11.1).
 * {@code dev}(개발 컨테이너)에는 Resend 키를 주지 않으므로, 키에 값이 있으면 파일 구현을 만들 때 실패해 앱이 뜨지 않는다(DEC-28 ④).
 */
@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(MailSendProperties.class)
public class MailSendConfiguration {

    @Bean
    @Profile({"local", "dev"})
    public MailSender fileMailSender(MailSendProperties properties, Clock clock, GitjoopProperties gitjoop,
                                     Environment environment) {
        if (RunEnvironment.of(environment) == RunEnvironment.DEVELOPMENT) {
            rejectResendApiKey(gitjoop.secrets().resendApiKey());
        }
        return new FileMailSender(Path.of(properties.outboxDir()), clock);
    }

    /** dev에서 RESEND_API_KEY에 값이 있으면 실패한다(공백만은 빈 값). 키 값은 메시지에 넣지 않는다. */
    static void rejectResendApiKey(String resendApiKey) {
        if (resendApiKey != null && !resendApiKey.isBlank()) {
            throw new IllegalStateException(
                    "dev 프로필에는 RESEND_API_KEY를 넣지 않습니다 (DEC-28). 개발 설정(dev.env)에서 RESEND_API_KEY를 지우세요.");
        }
    }

    @Bean
    @Profile("!local & !dev")
    public MailSender resendMailSender(ObjectProvider<RestClient.Builder> builders,
                                       GitjoopProperties gitjoop, MailSendProperties properties) {
        // 받은 빌더를 바꾸지 않도록 복제해 Resend 전용 타임아웃을 넣는다 (전역 spring.http.clients.* 대신)
        RestClient.Builder builder = builders.getIfAvailable(RestClient::builder).clone()
                .requestFactory(ResendMailSender.requestFactory());
        return new ResendMailSender(builder, gitjoop.secrets().resendApiKey(), properties.resendBaseUrl());
    }
}
