package com.gitjoop.mail.bounce;

import org.jspecify.annotations.Nullable;

public class InvalidWebhookPayloadException extends RuntimeException {

    public InvalidWebhookPayloadException(String message, @Nullable Throwable cause) {
        super(message, cause);
    }
}
