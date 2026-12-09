package com.gitjoop.mail.alert;

import com.gitjoop.core.config.GitjoopProperties;
import com.gitjoop.core.port.OperatorAlertPort;
import com.gitjoop.mail.send.MailSendProperties;
import java.nio.file.Path;
import java.time.Clock;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.web.client.RestClient;

/**
 * {@link OperatorAlertPort} 구현 고르기 (01-backend-setup.md §5.4, BE-031): {@code local}·{@code dev} 프로필은 파일 저장, 그 밖에는 디스코드 웹훅
 * (01-backend-setup.md §11.1).
 */
@Configuration(proxyBeanMethods = false)
public class OperatorAlertConfiguration {

    @Bean
    @Profile({"local", "dev"})
    public OperatorAlertPort fileOperatorAlertSender(
            MailSendProperties mailSend, Clock clock, GitjoopProperties gitjoop) {
        return new FileOperatorAlertSender(
                Path.of(mailSend.outboxDir()), clock, gitjoop.site().name());
    }

    @Bean
    @Profile("!local & !dev")
    public OperatorAlertPort discordOperatorAlertSender(
            ObjectProvider<RestClient.Builder> builders, GitjoopProperties gitjoop) {
        // 받은 빌더를 바꾸지 않도록 복제해 디스코드 전용 타임아웃을 넣는다
        RestClient.Builder builder = builders.getIfAvailable(RestClient::builder)
                .clone()
                .requestFactory(DiscordOperatorAlertSender.requestFactory());
        return new DiscordOperatorAlertSender(
                builder, gitjoop.secrets().discordWebhookUrl(), gitjoop.site().name());
    }
}
