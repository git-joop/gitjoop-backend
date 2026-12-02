package com.gitjoop.mail.alert;

import com.gitjoop.core.view.AlertType;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;

/**
 * 운영자 알림 글 (02-architecture.md §2.4 "알림 모양"). 첫 줄 {@code [{site.name} 운영] {AlertType.label()} {M/D}}, 빈 줄, 내용.
 * 디스코드 한도 {@value #MAX_LENGTH}자를 넘으면 {@code MAX_LENGTH - 1}자로 자르고 {@code …}를 붙인다.
 */
public final class OperatorAlertContent {

    /** 디스코드 메시지 {@code content} 한도. */
    public static final int MAX_LENGTH = 2000;
    static final String ELLIPSIS = "…";
    private static final DateTimeFormatter MONTH_DAY = DateTimeFormatter.ofPattern("M/d");

    private OperatorAlertContent() {
    }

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
            end--; // 서로게이트 쌍을 반으로 자르지 않는다
        }
        return content.substring(0, end) + ELLIPSIS;
    }
}
