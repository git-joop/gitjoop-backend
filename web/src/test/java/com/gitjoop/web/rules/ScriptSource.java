package com.gitjoop.web.rules;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * 자바스크립트 파일을 한 번 훑어 주석과 코드를 나눈다 (06-code-rules.md FS-8, C-1~C-3). 따옴표({@code '}·{@code "}·{@code `}) 안과
 * 정규식 글자({@code /…/}) 안의 {@code //}·{@code /*}·따옴표는 주석·문자열로 보지 않는다. 템플릿 글자의 {@code ${…}} 안은 다시 코드로 읽는다.
 * 정규식 글자인지 나눗셈인지는 앞 토큰으로 가린다: 앞이 값(이름·숫자·{@code )}·{@code ]}·문자열)이면 나눗셈, 그 밖(연산자·여는 괄호·{@code ;}·
 * {@code }}·파일 머리·{@code return} 같은 키워드)이면 정규식.
 *
 * @param comments 찾은 주석 차례대로
 * @param code 주석 글자를 공백으로 바꾼 본문(줄바꿈은 그대로라 줄 번호가 맞다)
 * @param strings 따옴표 안 글자(따옴표 포함). 템플릿 글자의 {@code ${…}} 안 문자열도 따로 하나씩 들어간다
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
        Lexer lexer = new Lexer(js);
        lexer.code(false);
        return new ScriptSource(List.copyOf(lexer.comments), lexer.code.toString(), List.copyOf(lexer.strings));
    }

    /** 앞 토큰이 이 키워드면 다음 {@code /}는 정규식 글자의 시작이다. */
    private static final Set<String> BEFORE_REGEX_KEYWORDS = Set.of(
            "return",
            "typeof",
            "instanceof",
            "in",
            "of",
            "new",
            "delete",
            "void",
            "throw",
            "case",
            "do",
            "else",
            "yield",
            "await");

    /** 앞 글자가 이 중 하나면 다음 {@code /}는 정규식 글자의 시작이다. */
    private static final String BEFORE_REGEX_PUNCTUATION = "(,=:[!&|?{};+-*%<>~^";

    private static final class Lexer {

        private final String js;
        private final StringBuilder code;
        private final List<Comment> comments = new ArrayList<>();
        private final List<String> strings = new ArrayList<>();
        private int i;
        private char prev;
        private final StringBuilder word = new StringBuilder();
        private boolean wordOpen;

        Lexer(String js) {
            this.js = js;
            this.code = new StringBuilder(js.length());
        }

        /** 코드를 읽는다. {@code inTemplate}이면 짝이 없는 {@code }}에서 멈추고 {@code i}는 그 {@code }}를 가리킨다. */
        void code(boolean inTemplate) {
            int depth = 0;
            while (i < js.length()) {
                char c = js.charAt(i);
                char next = at(i + 1);
                if (c == '\'' || c == '"') {
                    quoted(c);
                    afterValue();
                } else if (c == '`') {
                    template();
                    afterValue();
                } else if (c == '/' && next == '/') {
                    lineComment();
                } else if (c == '/' && next == '*') {
                    blockComment();
                } else if (c == '/' && regexAllowed()) {
                    regex();
                    afterValue();
                } else {
                    if (inTemplate && c == '}') {
                        if (depth == 0) {
                            return;
                        }
                        depth--;
                    } else if (inTemplate && c == '{') {
                        depth++;
                    }
                    code.append(c);
                    i++;
                    track(c);
                }
            }
        }

        private char at(int index) {
            return index < js.length() ? js.charAt(index) : 0;
        }

        private void track(char c) {
            if (Character.isWhitespace(c)) {
                wordOpen = false;
                return;
            }
            if (Character.isJavaIdentifierPart(c)) {
                if (!wordOpen) {
                    word.setLength(0);
                    wordOpen = true;
                }
                word.append(c);
            } else {
                wordOpen = false;
                word.setLength(0);
            }
            prev = c;
        }

        private void afterValue() {
            prev = '0';
            word.setLength(0);
            wordOpen = false;
        }

        private boolean regexAllowed() {
            if (prev == 0) {
                return true;
            }
            if (Character.isJavaIdentifierPart(prev)) {
                return BEFORE_REGEX_KEYWORDS.contains(word.toString());
            }
            return BEFORE_REGEX_PUNCTUATION.indexOf(prev) >= 0;
        }

        private void quoted(char quote) {
            int start = i;
            i++;
            while (i < js.length() && js.charAt(i) != quote && js.charAt(i) != '\n') {
                i += js.charAt(i) == '\\' ? 2 : 1;
            }
            i = Math.min(i, js.length());
            if (i < js.length() && js.charAt(i) == quote) {
                i++;
            }
            String literal = js.substring(start, i);
            strings.add(literal);
            code.append(literal);
        }

        private void template() {
            int start = i;
            code.append('`');
            i++;
            while (i < js.length()) {
                char c = js.charAt(i);
                if (c == '\\') {
                    int end = Math.min(i + 2, js.length());
                    code.append(js, i, end);
                    i = end;
                } else if (c == '`') {
                    code.append(c);
                    i++;
                    break;
                } else if (c == '$' && at(i + 1) == '{') {
                    code.append("${");
                    i += 2;
                    prev = '{';
                    word.setLength(0);
                    wordOpen = false;
                    code(true);
                    if (i < js.length()) {
                        code.append('}');
                        i++;
                    }
                } else {
                    code.append(c);
                    i++;
                }
            }
            strings.add(js.substring(start, i));
        }

        private void regex() {
            int start = i;
            i++;
            boolean inClass = false;
            while (i < js.length() && js.charAt(i) != '\n') {
                char c = js.charAt(i);
                if (c == '\\') {
                    i += 2;
                    continue;
                }
                i++;
                if (c == '[') {
                    inClass = true;
                } else if (c == ']') {
                    inClass = false;
                } else if (c == '/' && !inClass) {
                    break;
                }
            }
            while (i < js.length() && Character.isLetter(js.charAt(i))) {
                i++;
            }
            i = Math.min(i, js.length());
            code.append(js, start, i);
        }

        private void lineComment() {
            int end = js.indexOf('\n', i);
            end = end < 0 ? js.length() : end;
            int lineStart = js.lastIndexOf('\n', i - 1) + 1;
            boolean wholeLine = js.substring(lineStart, i).isBlank();
            comments.add(new Comment(lineOf(i), js.substring(i + 2, end), true, wholeLine));
            code.append(" ".repeat(end - i));
            i = end;
        }

        private void blockComment() {
            int close = js.indexOf("*/", i + 2);
            int end = close < 0 ? js.length() : close + 2;
            String text = js.substring(i + 2, close < 0 ? js.length() : close);
            comments.add(new Comment(lineOf(i), text, false, false));
            code.append(js.substring(i, end).replaceAll("[^\n]", " "));
            i = end;
        }

        private int lineOf(int index) {
            int line = 1;
            for (int k = 0; k < index; k++) {
                if (js.charAt(k) == '\n') {
                    line++;
                }
            }
            return line;
        }
    }
}
