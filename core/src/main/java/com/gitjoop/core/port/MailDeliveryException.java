package com.gitjoop.core.port;

/** 메일을 보내지 못했을 때 포트 구현이 던진다. */
public class MailDeliveryException extends RuntimeException {

    public MailDeliveryException(String message, Throwable cause) {
        super(message, cause);
    }

    public MailDeliveryException(String message) {
        super(message);
    }
}
