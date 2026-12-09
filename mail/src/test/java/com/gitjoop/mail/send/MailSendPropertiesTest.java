package com.gitjoop.mail.send;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Configuration;

/** BE-055 (C-5 ①): 설정이 없으면 Resend 주소는 https://api.resend.com, 메일 파일 폴더는 var/mail이다. */
class MailSendPropertiesTest {

    @Configuration(proxyBeanMethods = false)
    @EnableConfigurationProperties(MailSendProperties.class)
    static class Config {}

    @Test
    void 설정이_없으면_기본값을_쓴다() {
        new ApplicationContextRunner().withUserConfiguration(Config.class).run(context -> {
            MailSendProperties properties = context.getBean(MailSendProperties.class);
            assertThat(properties.resendBaseUrl()).isEqualTo("https://api.resend.com");
            assertThat(properties.outboxDir()).isEqualTo("var/mail");
        });
    }
}
