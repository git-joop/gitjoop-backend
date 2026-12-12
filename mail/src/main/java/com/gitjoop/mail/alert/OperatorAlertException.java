package com.gitjoop.mail.alert;

import org.jspecify.annotations.Nullable;

public class OperatorAlertException extends RuntimeException {

    private final @Nullable String reason;

    public OperatorAlertException(String message) {
        super(message);
        this.reason = null;
    }

    public OperatorAlertException(String message, String reason) {
        super(message);
        this.reason = reason;
    }

    public @Nullable String reason() {
        return reason;
    }
}
