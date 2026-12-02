package com.gitjoop.core.log;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

/** BE-021 수용 기준: {@code LogSafe.describe(new A(new B()))}가 {@code A ← B}이고 메시지를 담지 않는다. */
class LogSafeTest {

    static class A extends RuntimeException {
        A(String message, Throwable cause) {
            super(message, cause);
        }
    }

    static class B extends RuntimeException {
        B(String message) {
            super(message);
        }
    }

    @Test
    void 원인_사슬의_클래스_단순_이름만_잇는다() {
        String described = LogSafe.describe(new A("Key (email)=(someone@example.com)", new B("someone@example.com")));

        assertThat(described).isEqualTo("A ← B");
        assertThat(described).doesNotContain("someone@example.com").doesNotContain("Key");
    }

    @Test
    void 원인이_없으면_자기_이름만() {
        assertThat(LogSafe.describe(new IllegalStateException("x"))).isEqualTo("IllegalStateException");
    }

    @Test
    void 원인이_순환해도_멈춘다() {
        RuntimeException a = new RuntimeException("a");
        IllegalStateException b = new IllegalStateException("b", a);
        a.initCause(b);

        assertThat(LogSafe.describe(a)).isEqualTo("RuntimeException ← IllegalStateException");
    }

    @Test
    void null이면_빈_문자열() {
        assertThat(LogSafe.describe(null)).isEmpty();
    }
}
