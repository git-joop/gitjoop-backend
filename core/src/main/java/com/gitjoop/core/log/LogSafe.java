package com.gitjoop.core.log;

import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Set;

/**
 * 이메일을 다루는 코드가 예외를 로그·DB에 남길 때 쓰는 도우미 (02-architecture.md §4.3, BE-021).
 *
 * <p>예외 메시지에는 이메일이 들어갈 수 있으므로(예: PostgreSQL 유일 제약 오류의 {@code Key (email)=(…)},
 * Resend 오류 본문) 메시지·스택 대신 예외 클래스 이름 사슬만 남긴다.
 */
public final class LogSafe {

    static final String SEPARATOR = " ← ";

    private LogSafe() {
    }

    /**
     * 예외 클래스 단순 이름을 원인 사슬 순서로 이은 문자열. 예: {@code DataIntegrityViolationException ← PSQLException}.
     * 메시지는 담지 않는다. 원인이 순환해도 한 번 나온 예외에서 멈춘다. {@code null}이면 빈 문자열.
     */
    public static String describe(Throwable e) {
        StringBuilder sb = new StringBuilder();
        Set<Throwable> seen = Collections.newSetFromMap(new IdentityHashMap<>());
        for (Throwable t = e; t != null && seen.add(t); t = t.getCause()) {
            if (!sb.isEmpty()) {
                sb.append(SEPARATOR);
            }
            sb.append(t.getClass().getSimpleName());
        }
        return sb.toString();
    }
}
