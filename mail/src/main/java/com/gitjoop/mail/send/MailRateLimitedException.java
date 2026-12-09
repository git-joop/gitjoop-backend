package com.gitjoop.mail.send;

import java.time.Duration;
import java.util.Optional;

public class MailRateLimitedException extends MailSendException {

    private final Duration retryAfter;

    public MailRateLimitedException(String message, Duration retryAfter, Throwable cause) {
        super(message, cause);
        this.retryAfter = retryAfter;
    }

    public Optional<Duration> retryAfter() {
        return Optional.ofNullable(retryAfter);
    }
}
