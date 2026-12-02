package com.gitjoop.mail.send;

import java.time.Duration;
import java.util.Optional;

/**
 * 메일 서비스가 요청 수 초과({@code 429})로 답했을 때 (01-backend-setup.md §5.2 "429 구분").
 * 메일을 받지 않은 응답이므로 다시 보내도 두 번 가지 않는다. 다시 보낼지는 부르는 쪽이 정한다
 * (정기 메일은 02-architecture.md §2.4 "429 예외", 인증 메일·운영자 알림은 다시 보내지 않음).
 */
public class MailRateLimitedException extends MailSendException {

    private final Duration retryAfter;

    /**
     * @param retryAfter 응답의 {@code Retry-After}(초). 없거나 읽을 수 없으면 {@code null}
     */
    public MailRateLimitedException(String message, Duration retryAfter, Throwable cause) {
        super(message, cause);
        this.retryAfter = retryAfter;
    }

    /** 응답의 {@code Retry-After}. 헤더가 없거나 숫자(초)가 아니면 비어 있다. */
    public Optional<Duration> retryAfter() {
        return Optional.ofNullable(retryAfter);
    }
}
