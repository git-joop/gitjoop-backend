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
        RestClient.Builder builder = builders.getIfAvailable(RestClient::builder)
                .clone()
                .requestFactory(DiscordOperatorAlertSender.requestFactory());
        return new DiscordOperatorAlertSender(
                builder, gitjoop.secrets().discordWebhookUrl(), gitjoop.site().name());
    }
}
