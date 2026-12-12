package com.gitjoop.mail.alert;

import com.gitjoop.core.port.AlertType;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;

public final class OperatorAlertContent {

    public static final int MAX_LENGTH = 2000;

    static final String ELLIPSIS = "…";
    private static final DateTimeFormatter MONTH_DAY = DateTimeFormatter.ofPattern("M/d");

    private OperatorAlertContent() {}

    public static String of(String siteName, AlertType type, LocalDate date, String message) {
        String content = "[" + siteName + " 운영] " + type.label() + " " + MONTH_DAY.format(date) + "\n\n"
                + (message == null ? "" : message);
        return truncate(content);
    }

    static String truncate(String content) {
        if (content.length() <= MAX_LENGTH) {
            return content;
        }
        int end = MAX_LENGTH - 1;
        if (Character.isHighSurrogate(content.charAt(end - 1))) {
            end--;
        }
        return content.substring(0, end) + ELLIPSIS;
    }
}
