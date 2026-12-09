package com.gitjoop.core.subscription;

import java.util.Locale;
import java.util.Optional;
import java.util.regex.Pattern;

final class EmailAddress {

    static final int MAX_LENGTH = 254;
    static final int MAX_LOCAL_LENGTH = 64;

    private static final String ATOM = "[a-z0-9!#$%&'*+/=?^_`{|}~-]+";
    private static final String LABEL = "[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?";
    private static final Pattern PATTERN =
            Pattern.compile("^" + ATOM + "(?:\\." + ATOM + ")*@" + LABEL + "(?:\\." + LABEL + ")+$");

    private EmailAddress() {}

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
