package com.gitjoop.mail.bounce;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.Optional;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

/** BE-055 (C-5 ①): Resend 이벤트 시각은 ISO-8601과 공백 구분·짧은 오프셋 모양을 모두 읽고, 오프셋이 없으면 빈 값이다. */
class BounceEventTimeTest {

    private static Optional<Instant> createdAt(String value) {
        return BounceService.parse("{\"type\":\"email.bounced\",\"data\":{\"created_at\":\"" + value + "\"}}")
                .createdAt();
    }

    @ParameterizedTest
    @CsvSource({
        "2026-11-30T00:00:00.000Z, 2026-11-30T00:00:00Z",
        "2026-11-30 00:00:00.000+00, 2026-11-30T00:00:00Z",
        "2026-11-30 09:00:00.000+0900, 2026-11-30T00:00:00Z",
        "2026-11-30T09:00:00+09:00, 2026-11-30T00:00:00Z",
        "2026-11-30 09:00:00.123456+09, 2026-11-30T00:00:00.123456Z"
    })
    void Resend_시각은_ISO와_공백_구분_짧은_오프셋을_모두_읽는다(String value, String expected) {
        assertThat(createdAt(value)).contains(Instant.parse(expected));
    }

    @ParameterizedTest
    @ValueSource(strings = {"2026-11-30 00:00:00.000", "2026-11-30T00:00:00", "어제"})
    void 오프셋이_없거나_읽을_수_없는_시각은_빈_값이다(String value) {
        assertThat(createdAt(value)).isEmpty();
    }
}
