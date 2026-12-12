package com.gitjoop.web.rules;

import java.util.ArrayList;
import java.util.List;

/**
 * 자바스크립트 파일을 한 번 훑어 주석과 코드를 나눈다 (06-code-rules.md FS-8, C-1~C-3). 따옴표({@code '}·{@code "}·{@code `}) 안의
 * {@code //}·{@code /*}는 주석으로 보지 않는다. 정규식 글자({@code /…/})는 따로 읽지 않는다.
 *
 * @param comments 찾은 주석 차례대로
 * @param code 주석 글자를 공백으로 바꾼 본문(줄바꿈은 그대로라 줄 번호가 맞다)
 * @param strings 따옴표 안 글자(따옴표 포함)
 */
record ScriptSource(List<Comment> comments, String code, List<String> strings) {

    /**
     * 주석 하나.
     *
     * @param line 시작 줄(1부터)
     * @param text 주석 기호를 뺀 내용
     * @param lineComment {@code //} 주석이면 참, {@code /* *}{@code /}이면 거짓
     * @param wholeLine {@code //} 앞에 공백뿐이면 참
     */
    record Comment(int line, String text, boolean lineComment, boolean wholeLine) {}

    static ScriptSource parse(String js) {
        List<Comment> comments = new ArrayList<>();
        List<String> strings = new ArrayList<>();
        StringBuilder code = new StringBuilder(js.length());
        int line = 1;
        int lineStart = 0;
        int i = 0;
        while (i < js.length()) {
            char c = js.charAt(i);
            char next = i + 1 < js.length() ? js.charAt(i + 1) : 0;
            if (c == '\'' || c == '"' || c == '`') {
                int end = i + 1;
                while (end < js.length() && js.charAt(end) != c) {
                    end += js.charAt(end) == '\\' ? 2 : 1;
                }
                end = Math.min(end + 1, js.length());
                String literal = js.substring(i, end);
                strings.add(literal);
                code.append(literal);
                line += (int) literal.chars().filter(ch -> ch == '\n').count();
                if (literal.contains("\n")) {
                    lineStart = i + literal.lastIndexOf('\n') + 1;
                }
                i = end;
            } else if (c == '/' && next == '/') {
                int end = js.indexOf('\n', i);
                end = end < 0 ? js.length() : end;
                boolean wholeLine = js.substring(lineStart, i).isBlank();
                comments.add(new Comment(line, js.substring(i + 2, end), true, wholeLine));
                code.append(" ".repeat(end - i));
                i = end;
            } else if (c == '/' && next == '*') {
                int close = js.indexOf("*/", i + 2);
                int end = close < 0 ? js.length() : close + 2;
                String text = js.substring(i + 2, close < 0 ? js.length() : close);
                comments.add(new Comment(line, text, false, false));
                String blanked = js.substring(i, end).replaceAll("[^\n]", " ");
                code.append(blanked);
                line += (int) text.chars().filter(ch -> ch == '\n').count();
                if (text.contains("\n")) {
                    lineStart = i + js.substring(i, end).lastIndexOf('\n') + 1;
                }
                i = end;
            } else {
                code.append(c);
                if (c == '\n') {
                    line++;
                    lineStart = i + 1;
                }
                i++;
            }
        }
        return new ScriptSource(comments, code.toString(), strings);
    }
}
