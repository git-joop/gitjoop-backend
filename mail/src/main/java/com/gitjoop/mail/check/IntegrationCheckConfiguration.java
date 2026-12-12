package com.gitjoop.mail.check;

import com.gitjoop.core.config.GitjoopProperties;
import com.gitjoop.core.port.OperatorAlertPort;
import com.gitjoop.mail.send.MailSender;
import java.time.Clock;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;

@Configuration(proxyBeanMethods = false)
@Profile("!local & !dev")
@ConditionalOnBooleanProperty("gitjoop.integration-check.enabled")
public class IntegrationCheckConfiguration {

    @Bean
    public IntegrationCheckService integrationCheckService(
            MailSender mailSender, OperatorAlertPort alerts, Clock clock, GitjoopProperties gitjoop) {
        return new IntegrationCheckService(
                mailSender,
                alerts,
                clock,
                gitjoop.site().name(),
                gitjoop.mail().fromAddress(),
                gitjoop.mail().operatorAddress());
    }

    @Bean
    public IntegrationCheckStartupListener integrationCheckStartupListener(IntegrationCheckService service) {
        return new IntegrationCheckStartupListener(service);
    }
}
