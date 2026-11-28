package com.gitjoop.mail.send;

import java.util.Map;

/**
 * 보낼 메일 1통. HTML과 텍스트 버전을 함께 보낸다 (03-frontend-stack.md §4).
 *
 * @param headers 추가 헤더. 예: List-Unsubscribe, List-Unsubscribe-Post (F-009)
 */
public record OutgoingMail(String from, String to, String subject, String html, String text,
                           Map<String, String> headers) {

    public OutgoingMail {
        headers = headers == null ? Map.of() : Map.copyOf(headers);
    }
}
