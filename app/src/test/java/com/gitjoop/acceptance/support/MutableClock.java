package com.gitjoop.acceptance.support;

import com.gitjoop.core.config.CoreConfiguration;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.concurrent.atomic.AtomicReference;

/**
 * 인수 테스트용 시계. 앱의 {@link Clock} 빈을 이것으로 바꾼다 (01-backend-setup.md §3, §7).
 * 시각은 테스트가 정한 값에서 멈춰 있고, {@link #set}·{@link #advance}로만 움직인다. 시간대는 {@code Asia/Seoul}.
 * 여러 스레드(가상 스레드 포함)에서 읽어도 안전하다.
 */
public class MutableClock extends Clock {

    /** 매 테스트 시작 시각: 2026-11-25(수) 05:00 KST. */
    public static final LocalDateTime DEFAULT_START = LocalDateTime.of(2026, 11, 25, 5, 0);

    private final AtomicReference<Instant> now = new AtomicReference<>();
    private final ZoneId zone;

    public MutableClock() {
        this(CoreConfiguration.ZONE);
        reset();
    }

    private MutableClock(ZoneId zone) {
        this.zone = zone;
    }

    /** 기본 시작 시각으로 되돌린다. */
    public void reset() {
        set(DEFAULT_START);
    }

    public void set(Instant instant) {
        now.set(instant);
    }

    /** KST 날짜·시각으로 맞춘다. */
    public void set(LocalDateTime kst) {
        set(kst.atZone(CoreConfiguration.ZONE).toInstant());
    }

    public void set(LocalDate date, LocalTime time) {
        set(LocalDateTime.of(date, time));
    }

    public void advance(Duration duration) {
        now.updateAndGet(i -> i.plus(duration));
    }

    /** 지금 KST 날짜. */
    public LocalDate today() {
        return LocalDate.ofInstant(instant(), CoreConfiguration.ZONE);
    }

    @Override
    public Instant instant() {
        return now.get();
    }

    @Override
    public ZoneId getZone() {
        return zone;
    }

    /** 시간대만 바꾼 시계도 같은 시각을 따라간다. */
    @Override
    public Clock withZone(ZoneId zone) {
        MutableClock parent = this;
        return new Clock() {
            @Override
            public ZoneId getZone() {
                return zone;
            }

            @Override
            public Clock withZone(ZoneId other) {
                return parent.withZone(other);
            }

            @Override
            public Instant instant() {
                return parent.instant();
            }
        };
    }
}
