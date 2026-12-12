package com.gitjoop.mail.send;

import java.util.Map;
import org.jspecify.annotations.Nullable;

public record OutgoingMail(
        String from, String to, String subject, @Nullable String html, String text, Map<String, String> headers) {

    public OutgoingMail {
        headers = headers == null ? Map.of() : Map.copyOf(headers);
    }
}
