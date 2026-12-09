package com.gitjoop.mail.send;

import jakarta.validation.constraints.NotBlank;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

@Validated
@ConfigurationProperties("gitjoop.mail-send")
public record MailSendProperties(
        @NotBlank @DefaultValue("https://api.resend.com") String resendBaseUrl,
        @NotBlank @DefaultValue("var/mail") String outboxDir) {}
