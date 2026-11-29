package com.gitjoop.mail.send;

import jakarta.validation.constraints.NotBlank;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

/**
 * 메일 발송 구현의 세부 설정 (mail 모듈 전용). 키 접두어는 {@code gitjoop.mail-send}.
 * 필수 값·비밀값은 core의 {@code GitjoopProperties}에 있다.
 *
 * @param resendBaseUrl Resend API 주소
 * @param outboxDir     local 프로필의 파일 {@link MailSender}가 메일을 저장할 폴더 ({@code var/}는 깃 제외)
 */
@Validated
@ConfigurationProperties("gitjoop.mail-send")
public record MailSendProperties(
        @NotBlank @DefaultValue("https://api.resend.com") String resendBaseUrl,
        @NotBlank @DefaultValue("var/mail") String outboxDir) {}
