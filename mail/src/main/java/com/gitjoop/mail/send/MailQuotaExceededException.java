package com.gitjoop.mail.send;

import com.gitjoop.core.delivery.SendQuota;

public class MailQuotaExceededException extends MailSendException {

    private final SendQuota quota;

    public MailQuotaExceededException(String message, SendQuota quota, Throwable cause) {
        super(message, cause);
        this.quota = quota;
    }

    public SendQuota quota() {
        return quota;
    }
}
