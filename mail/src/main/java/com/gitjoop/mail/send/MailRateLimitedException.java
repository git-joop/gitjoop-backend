package com.gitjoop.mail.send;

import java.time.Duration;
import java.util.Optional;
import org.jspecify.annotations.Nullable;

public class MailRateLimitedException extends MailSendException {

    private final @Nullable Duration retryAfter;

    public MailRateLimitedException(String message, @Nullable Duration retryAfter, Throwable cause) {
        super(message, cause);
        this.retryAfter = retryAfter;
    }

    public Optional<Duration> retryAfter() {
        return Optional.ofNullable(retryAfter);
    }
}
