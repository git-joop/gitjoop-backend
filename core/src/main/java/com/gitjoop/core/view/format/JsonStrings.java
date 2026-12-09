package com.gitjoop.core.view.format;

import java.util.ArrayList;
import java.util.List;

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
        boolean expectValue = true;
        while (i < end) {
            char c = s.charAt(i);
            if (Character.isWhitespace(c)) {
                i++;
                continue;
            }
            if (c == ',') {
                if (expectValue) {
                    return List.of();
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
                            return List.of();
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
            return List.of();
        }
        return out;
    }
}
