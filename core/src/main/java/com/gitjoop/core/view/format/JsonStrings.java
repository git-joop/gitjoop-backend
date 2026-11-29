package com.gitjoop.core.view.format;

import java.util.ArrayList;
import java.util.List;

/**
 * {@code ["a","b"]} 형식의 JSON 문자열 배열만 읽는 작은 파서 (introduction.evidence_ids).
 * core 모듈에 JSON 라이브러리 의존을 더하지 않기 위해 둔다. JSON 문법대로 원소 사이에 쉼표가 정확히 하나씩
 * 있어야 하고(빠지거나, 겹치거나, 맨 앞·맨 뒤에 있으면 안 됨), 원소는 문자열만 받는다.
 * 읽을 수 없으면 빈 목록을 돌려준다.
 */
final class JsonStrings {

    private JsonStrings() {}

    static List<String> parseArray(String json) {
        if (json == null || json.isBlank()) {
            return List.of();
        }
        String s = json.strip();
        if (s.length() < 2 || s.charAt(0) != '[' || s.charAt(s.length() - 1) != ']') {
            return List.of();
        }
        List<String> out = new ArrayList<>();
        int i = 1;
        int end = s.length() - 1;
        boolean expectValue = true; // 처음, 그리고 쉼표 뒤에는 문자열이 와야 한다
        while (i < end) {
            char c = s.charAt(i);
            if (Character.isWhitespace(c)) {
                i++;
                continue;
            }
            if (c == ',') {
                if (expectValue) {
                    return List.of(); // 맨 앞 쉼표, 겹친 쉼표
                }
                expectValue = true;
                i++;
                continue;
            }
            if (c != '"' || !expectValue) {
                return List.of();
            }
            StringBuilder sb = new StringBuilder();
            i++;
            boolean closed = false;
            while (i < end) {
                char ch = s.charAt(i++);
                if (ch == '"') {
                    closed = true;
                    break;
                }
                if (ch == '\\' && i < end) {
                    char esc = s.charAt(i++);
                    switch (esc) {
                        case 'n' -> sb.append('\n');
                        case 't' -> sb.append('\t');
                        case 'r' -> sb.append('\r');
                        case 'b' -> sb.append('\b');
                        case 'f' -> sb.append('\f');
                        case 'u' -> {
                            if (i + 4 > end) {
                                return List.of();
                            }
                            try {
                                sb.append((char) Integer.parseInt(s.substring(i, i + 4), 16));
                            } catch (NumberFormatException e) {
                                return List.of();
                            }
                            i += 4;
                        }
                        case '"', '\\', '/' -> sb.append(esc);
                        default -> {
                            return List.of(); // JSON에 없는 이스케이프
                        }
                    }
                } else {
                    sb.append(ch);
                }
            }
            if (!closed) {
                return List.of();
            }
            out.add(sb.toString());
            expectValue = false;
        }
        if (expectValue && !out.isEmpty()) {
            return List.of(); // 맨 뒤 쉼표
        }
        return out;
    }
}
