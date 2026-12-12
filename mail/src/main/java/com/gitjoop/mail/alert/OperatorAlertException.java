package com.gitjoop.mail.alert;

public class OperatorAlertException extends RuntimeException {

    private final String reason;

    public OperatorAlertException(String message) {
        super(message);
        this.reason = null;
    }

    public OperatorAlertException(String message, String reason) {
        super(message);
        this.reason = reason;
    }

    public String reason() {
        return reason;
    }
}
