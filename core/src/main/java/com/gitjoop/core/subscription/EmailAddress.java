package com.gitjoop.core.subscription;

import java.util.Locale;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * 구독 이메일 주소 형식 검사와 정규화 (F-001).
 *
 * <p>규칙: 앞뒤 공백은 지우고, ASCII가 아닌 문자가 있으면 형식 오류다. 그 뒤 전체를 소문자로 바꿔 같은 주소로 본다.
 * ASCII 검사를 소문자 변환보다 먼저 해야 켈빈 기호({@code U+212A})처럼 소문자로 바꾸면 {@code k}가 되는 문자가
 * 통과하지 않는다 (02-architecture.md §4.4). {@code 로컬@도메인} 형태이며
 * 로컬 부분은 RFC 5322 dot-atom(점으로 시작·끝나거나 연속 점 불가), 도메인은 점이 하나 이상 있는
 * 호스트 이름이다. 전체 길이는 254자 이하, 로컬 부분은 64자 이하.
 */
final class EmailAddress {

    static final int MAX_LENGTH = 254;
    static final int MAX_LOCAL_LENGTH = 64;

    private static final String ATOM = "[a-z0-9!#$%&'*+/=?^_`{|}~-]+";
    private static final String LABEL = "[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?";
    private static final Pattern PATTERN = Pattern.compile(
            "^" + ATOM + "(?:\\." + ATOM + ")*@" + LABEL + "(?:\\." + LABEL + ")+$");

    private EmailAddress() {}

    /** 형식이 맞으면 정규화한 주소, 아니면 빈 값. */
    static Optional<String> normalize(String raw) {
        if (raw == null) {
            return Optional.empty();
        }
        String stripped = raw.strip();
        if (!isAscii(stripped)) {
            return Optional.empty();
        }
        String email = stripped.toLowerCase(Locale.ROOT);
        if (email.length() > MAX_LENGTH || !PATTERN.matcher(email).matches()) {
            return Optional.empty();
        }
        if (email.indexOf('@') > MAX_LOCAL_LENGTH) {
            return Optional.empty();
        }
        return Optional.of(email);
    }

    private static boolean isAscii(String value) {
        return value.chars().allMatch(c -> c < 0x80);
    }
}
