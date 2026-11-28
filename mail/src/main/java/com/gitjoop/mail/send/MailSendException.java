package com.gitjoop.mail.send;

/** 메일 서비스 요청이 실패했을 때. */
public class MailSendException extends RuntimeException {

    public MailSendException(String message, Throwable cause) {
        super(message, cause);
    }

    public MailSendException(String message) {
        super(message);
    }
}
