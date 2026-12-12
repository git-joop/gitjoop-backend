package com.gitjoop.web.rules;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * FS-1 (06-code-rules.md §4): 템플릿 식에서 쓸 수 있는 것은 값 경로, null 검사 하나, 부정, {@code #lists.isEmpty}·{@code
 * #strings.isEmpty}, 기본값 {@code ?:}, 겹치지 않은 3항 하나, 글자 잇기뿐이다. {@code th:with}·{@code th:switch}·{@code
 * th:case}는 모두 막는다.
 *
 * <p>읽는 곳: HTML·텍스트 템플릿의 {@code th:*} 속성(텍스트 템플릿의 {@code [# th:…]} 포함)과 인라인 {@code [[…]]}·{@code [(…)]}.
 * 같은 검사가 mail 테스트(com.gitjoop.mail.rules.ExpressionRule)에도 있다(mail 테스트는 web 테스트 클래스를 쓸 수 없음).
 */
final class ExpressionRule {

    static final String MESSAGE = "[FS-1] 템플릿에서 판정·계산하지 않습니다(%s). 서버의 화면용 데이터(core.view record)에 값을 더해 달라고"
            + " 설계에 요청하고, 템플릿은 그 값을 그대로 쓰세요. (design/06-code-rules.md FS-1)";

    static final Pattern TH_ATTRIBUTE =
            Pattern.compile("(?<![\\w-])(?:data-)?th[:-]([a-zA-Z-]+)\\s*=\\s*(?:\"([^\"]*)\"|'([^']*)'|([^\\s\"'>]+))");
    static final Pattern INLINE = Pattern.compile("(?s)\\[\\[(.*?)]]|\\[\\((.*?)\\)]");
    static final Pattern PARSER_COMMENT = Pattern.compile("(?s)<!--/\\*.*?\\*/-->");
    static final Pattern METHOD_CALL = Pattern.compile("(#?[A-Za-z_][\\w.]*)\\s*\\(");
    static final Pattern COMPARISON = Pattern.compile("==|!=|<=|>=|<|>|\\b(?:eq|ne|lt|gt|le|ge)\\b");
    static final Pattern LOGIC = Pattern.compile("\\b(?:and|or|not)\\b|&&|\\|\\|");
    static final Pattern TYPE_OR_REGEX = Pattern.compile("\\b(?:instanceof|matches)\\b");
    static final Pattern PARAMETER_NAME = Pattern.compile("^\\s*[\\w-]+\\s*=(?!=)");
    static final Pattern EACH_PREFIX = Pattern.compile("^\\s*\\w+(?:\\s*,\\s*\\w+)?\\s*:");
    static final Pattern BOOLEAN_LITERAL = Pattern.compile("\\b(?:true|false)\\b");
    static final Pattern BOOLEAN_ONLY = Pattern.compile("[(\\s]*(true|false)[)\\s]*");
    static final Pattern BOOLEAN_VALUE = Pattern.compile("[$*]\\{[(\\s]*(true|false)[)\\s]*}");
    static final Pattern EMPTY_CONCAT = Pattern.compile("(?s).*\\x03\\s*\\+.*|.*\\+\\s*\\x03.*");
    static final String VALUE = " \u0001 ";
    static final String TEXT = " \u0002 ";
    static final String EMPTY_TEXT = " \u0003 ";
    static final List<String> FORBIDDEN_ATTRIBUTES = List.of("with", "switch", "case");
    static final List<String> CONDITION_ATTRIBUTES = List.of("if", "unless");
    static final List<String> NO_EXPRESSION = List.of("fragment", "remove", "inline", "block");

    private ExpressionRule() {}

    /** {@code source}(템플릿 파일 내용)의 FS-1 위반 메시지. */
    static List<String> violations(String file, String source) {
        String text = PARSER_COMMENT.matcher(source).replaceAll("");
        List<String> out = new ArrayList<>();
        Matcher attr = TH_ATTRIBUTE.matcher(text);
        while (attr.find()) {
            String name = attr.group(1);
            String value = attributeValue(attr);
            String where = file + ": th:" + name + "=\"" + value.replaceAll("\\s+", " ") + "\"";
            if (FORBIDDEN_ATTRIBUTES.contains(name)) {
                out.add(message(where, "th:" + name));
                continue;
            }
            if (NO_EXPRESSION.contains(name)) {
                continue;
            }
            if (name.equals("each")) {
                value = EACH_PREFIX.matcher(value).replaceFirst("");
            }
            List<String> parts = name.equals("attr") || name.equals("attrappend") || name.equals("attrprepend")
                    ? assignments(value)
                    : List.of(value);
            for (String part : parts) {
                String expression = CONDITION_ATTRIBUTES.contains(name) ? unquoteBooleans(part) : part;
                for (String reason : reasons(expression)) {
                    out.add(message(where, reason));
                }
            }
        }
        Matcher inline = INLINE.matcher(text);
        while (inline.find()) {
            String expr = inline.group(1) != null ? inline.group(1) : inline.group(2);
            for (String reason : reasons(expr)) {
                out.add(message(file + ": " + inline.group(), reason));
            }
        }
        return out;
    }

    /** 큰따옴표·작은따옴표·따옴표 없는 속성 값. 따옴표 없는 값 끝의 {@code /}({@code />})는 뺀다. */
    static String attributeValue(Matcher attr) {
        if (attr.group(2) != null) {
            return attr.group(2);
        }
        if (attr.group(3) != null) {
            return attr.group(3);
        }
        return attr.group(4).replaceFirst("/$", "");
    }

    /**
     * {@code th:if}·{@code th:unless}에서 Thymeleaf는 글자를 앞뒤 공백을 떼고 소문자로 바꿔 {@code true}·{@code false}로 읽으므로
     * ({@code EvaluationUtils.evaluateAsBoolean}), 그렇게 읽히는 글자 {@code '…'}와 치환 {@code |…|}({@code |${false}|} 포함)를 리터럴
     * {@code true}·{@code false}로 바꿔 불리언 3항 검사가 보게 한다.
     */
    static String unquoteBooleans(String expression) {
        StringBuilder out = new StringBuilder();
        int i = 0;
        while (i < expression.length()) {
            char c = expression.charAt(i);
            if (c == '\'' || c == '|') {
                int end = c == '\'' ? endOfLiteral(expression, i) : expression.indexOf('|', i + 1);
                end = end < 0 ? expression.length() - 1 : end;
                String literal = expression.substring(i, end + 1);
                String content = literal.length() < 2 ? "" : literal.substring(1, literal.length() - 1);
                String text = c == '|' ? BOOLEAN_VALUE.matcher(content).replaceAll("$1") : content;
                String word = text.strip().toLowerCase(Locale.ROOT);
                out.append(word.equals("true") || word.equals("false") ? " " + word + " " : literal);
                i = end + 1;
            } else {
                out.append(expression.charAt(i++));
            }
        }
        return out.toString();
    }

    static String message(String where, String reason) {
        return MESSAGE.formatted(where + " — " + reason);
    }

    /** {@code th:attr}의 {@code 이름=식, 이름=식}에서 식들. */
    static List<String> assignments(String value) {
        List<String> out = new ArrayList<>();
        for (String piece : splitTopLevel(value, ',')) {
            int eq = piece.indexOf('=');
            out.add(eq < 0 ? piece : piece.substring(eq + 1));
        }
        return out;
    }

    /** 표준 식 하나의 위반 이유들. */
    static List<String> reasons(String expression) {
        List<String> reasons = new ArrayList<>();
        List<String> inner = new ArrayList<>();
        String outer = mask(expression, inner, reasons);
        check(outer, reasons);
        for (String in : inner) {
            String body = maskLiterals(in);
            if (body.contains("T(")) {
                reasons.add("T(…) 정적 참조");
            }
            if (body.trim().startsWith("@")) {
                reasons.add("${@빈} 참조");
            }
            if (body.matches("(?s).*\\.[?!^$]\\[.*")) {
                reasons.add("선택·투영 .?[ .![");
            }
            Matcher call = METHOD_CALL.matcher(body);
            while (call.find()) {
                String fn = call.group(1);
                if (!fn.equals("#lists.isEmpty") && !fn.equals("#strings.isEmpty")) {
                    reasons.add("메서드 호출 " + fn + "(…)");
                }
            }
            check(body, reasons);
        }
        return reasons;
    }

    private static void check(String code, List<String> reasons) {
        if (LOGIC.matcher(code).find()) {
            reasons.add("and·or·not");
        }
        Matcher typeOrRegex = TYPE_OR_REGEX.matcher(code);
        while (typeOrRegex.find()) {
            reasons.add("판정 연산자 " + typeOrRegex.group());
        }
        Matcher cmp = COMPARISON.matcher(code);
        while (cmp.find()) {
            String before = code.substring(0, cmp.start()).trim();
            String after = code.substring(cmp.end()).trim();
            boolean nullCheck = (cmp.group().equals("==") || cmp.group().equals("!="))
                    && (after.matches("(?s)null\\b.*") || before.matches("(?s).*\\bnull"));
            if (!nullCheck) {
                reasons.add("null 아닌 값과의 비교 " + cmp.group());
            }
        }
        if (ternaries(code) > 1) {
            reasons.add("겹친 3항");
        } else if (ternaries(code) == 1
                && BOOLEAN_LITERAL.matcher(code.substring(ternary(code))).find()) {
            reasons.add("값 쪽에 true·false가 있는 3항");
        }
        if (code.matches("(?s).*[-*/%].*")) {
            reasons.add("계산(- * / %)");
        }
        if (hasArithmeticPlus(code)) {
            reasons.add("글자 잇기가 아닌 +");
        }
        if (EMPTY_CONCAT.matcher(code).matches()) {
            reasons.add("빈 글자 잇기 + ''");
        }
    }

    /** 글자 잇기({@code 'a' + x}, 한쪽이 {@link #TEXT} 또는 {@link #EMPTY_TEXT})가 아니거나 {@code [ ]} 안에 있는 {@code +}가 있는지. */
    static boolean hasArithmeticPlus(String code) {
        int bracket = 0;
        for (int j = 0; j < code.length(); j++) {
            char c = code.charAt(j);
            if (c == '[') {
                bracket++;
            } else if (c == ']') {
                bracket--;
            } else if (c == '+') {
                String before = code.substring(0, j).stripTrailing();
                String after = code.substring(j + 1).stripLeading();
                boolean literal = before.matches("(?s).*[\\x02\\x03]") || after.matches("(?s)[\\x02\\x03].*");
                if (bracket > 0 || !literal) {
                    return true;
                }
            }
        }
        return false;
    }

    /** {@code ?:}(기본값)·{@code ?.}를 뺀 3항 {@code ?}의 수. */
    static int ternaries(String code) {
        int n = 0;
        for (int i = 0; i < code.length(); i++) {
            if (isTernary(code, i)) {
                n++;
            }
        }
        return n;
    }

    /** 첫 3항 {@code ?}의 자리. 없으면 글 길이. */
    static int ternary(String code) {
        for (int i = 0; i < code.length(); i++) {
            if (isTernary(code, i)) {
                return i;
            }
        }
        return code.length();
    }

    private static boolean isTernary(String code, int i) {
        char next = i + 1 < code.length() ? code.charAt(i + 1) : ' ';
        return code.charAt(i) == '?' && next != ':' && next != '.' && next != '[';
    }

    /**
     * 식의 바깥 모양: {@code ${…}}·{@code *{…}}는 {@link #VALUE}(안쪽이 {@code true}·{@code false}뿐이면 그 글자)로 바꾸고 안쪽을
     * {@code inner}에 모은다. {@code @{…}}·{@code ~{…}}·{@code #{…}}와 글자({@code '…'}, {@code |…|})는 {@link #TEXT}(빈 글자
     * {@code ''}는 {@link #EMPTY_TEXT})로 바꾸되 그 안의 {@code ${…}}도 {@code inner}에 모은다. {@code @{…}}·{@code ~{…}}·{@code
     * #{…}}의 괄호 인자({@code ~{f :: x(인자)}}, {@code @{/p(이름=인자)}})는 {@code ${…}} 밖 모양도 {@code reasons}에 검사한다. {@code |…|}의
     * {@code ${…}} 밖은 글자라 검사하지 않고, 그 글자가 비었으면({@code |${x}|}) {@code reasons}에 넣는다.
     */
    static String mask(String expr, List<String> inner, List<String> reasons) {
        StringBuilder out = new StringBuilder();
        int i = 0;
        while (i < expr.length()) {
            char c = expr.charAt(i);
            char next = i + 1 < expr.length() ? expr.charAt(i + 1) : ' ';
            if ((c == '$' || c == '*') && next == '{') {
                int end = closing(expr, i + 1);
                String body = expr.substring(i + 2, end);
                inner.add(body);
                Matcher bool = BOOLEAN_ONLY.matcher(body);
                out.append(bool.matches() ? " " + bool.group(1) + " " : VALUE);
                i = end + 1;
            } else if ((c == '@' || c == '~' || c == '#') && next == '{') {
                int end = closing(expr, i + 1);
                String shape = mask(expr.substring(i + 2, end), inner, reasons);
                for (String argument : arguments(shape)) {
                    check(argument, reasons);
                }
                out.append(TEXT);
                i = end + 1;
            } else if (c == '\'') {
                int end = endOfLiteral(expr, i);
                out.append(end == i + 1 ? EMPTY_TEXT : TEXT);
                i = end + 1;
            } else if (c == '|') {
                int end = expr.indexOf('|', i + 1);
                end = end < 0 ? expr.length() : end;
                String text = mask(expr.substring(i + 1, end), inner, reasons);
                if (text.replace(VALUE, "").isEmpty()) {
                    reasons.add("빈 글자 치환 |${…}|");
                }
                out.append(TEXT);
                i = end + 1;
            } else {
                out.append(c);
                i++;
            }
        }
        return out.toString();
    }

    /** 바깥 모양에서 맨 바깥 괄호 안의 인자들(쉼표로 나누고 {@code 이름=}을 뺀 것). */
    static List<String> arguments(String shape) {
        List<String> out = new ArrayList<>();
        int depth = 0;
        int start = 0;
        for (int j = 0; j < shape.length(); j++) {
            char c = shape.charAt(j);
            if (c == '(' && depth++ == 0) {
                start = j + 1;
            } else if (c == ')' && depth > 0 && --depth == 0) {
                for (String piece : splitTopLevel(shape.substring(start, j), ',')) {
                    out.add(PARAMETER_NAME.matcher(piece).replaceFirst(""));
                }
            }
        }
        return out;
    }

    /** {@code ${…}} 안쪽의 글자 {@code '…'}를 {@link #TEXT}(빈 글자 {@code ''}는 {@link #EMPTY_TEXT})로 바꾼 것. */
    static String maskLiterals(String code) {
        StringBuilder out = new StringBuilder();
        int i = 0;
        while (i < code.length()) {
            if (code.charAt(i) == '\'') {
                int end = endOfLiteral(code, i);
                out.append(end == i + 1 ? EMPTY_TEXT : TEXT);
                i = end + 1;
            } else {
                out.append(code.charAt(i++));
            }
        }
        return out.toString();
    }

    private static int endOfLiteral(String s, int start) {
        for (int j = start + 1; j < s.length(); j++) {
            if (s.charAt(j) == '\\') {
                j++;
            } else if (s.charAt(j) == '\'') {
                return j;
            }
        }
        return s.length() - 1;
    }

    private static int closing(String s, int open) {
        int depth = 0;
        for (int j = open; j < s.length(); j++) {
            char c = s.charAt(j);
            if (c == '\'') {
                j = endOfLiteral(s, j);
            } else if (c == '{') {
                depth++;
            } else if (c == '}' && --depth == 0) {
                return j;
            }
        }
        return s.length() - 1;
    }

    static List<String> splitTopLevel(String s, char separator) {
        List<String> out = new ArrayList<>();
        int depth = 0;
        int start = 0;
        for (int j = 0; j < s.length(); j++) {
            char c = s.charAt(j);
            if (c == '\'') {
                j = endOfLiteral(s, j);
            } else if (c == '{' || c == '(' || c == '[') {
                depth++;
            } else if (c == '}' || c == ')' || c == ']') {
                depth--;
            } else if (c == separator && depth == 0) {
                out.add(s.substring(start, j));
                start = j + 1;
            }
        }
        out.add(s.substring(start));
        return out;
    }
}
