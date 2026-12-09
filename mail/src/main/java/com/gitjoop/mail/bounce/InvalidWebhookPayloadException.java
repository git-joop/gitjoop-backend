package com.gitjoop.mail.bounce;

public class InvalidWebhookPayloadException extends RuntimeException {

    public InvalidWebhookPayloadException(String message, Throwable cause) {
        super(message, cause);
    }
}
