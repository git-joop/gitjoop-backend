package com.gitjoop.core.testsupport;

import com.gitjoop.core.config.CoreConfiguration;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicReference;

/**
 * 테스트용 시계. 모든 모듈의 테스트가 이 하나를 쓴다 (TE-010). 고정 시계만 필요하면 {@link Clock#fixed}를 쓴다.
 *
 * <ul>
 *   <li>시각은 테스트가 정한 값에서 멈춰 있고 {@link #set}·{@link #advance}·{@link #reset}으로만 움직인다.</li>
 *   <li>기본 시간대는 {@code Asia/Seoul}({@link CoreConfiguration#ZONE}). {@code set(LocalDateTime)} 등 날짜·시각을 받는
 *       메서드도 KST로 읽는다.</li>
 *   <li>{@link #withZone}으로 만든 시계는 같은 원본 시각을 함께 쓴다. 나중에 원본에 {@code set()}해도 따라간다.</li>
 *   <li>여러 스레드(가상 스레드 포함)에서 읽고 바꿔도 안전하다.</li>
 * </ul>
 */
public final class MutableClock extends Clock {

    /** 따로 정하지 않았을 때의 시작 시각: 2026-11-25(수) 05:00 KST. */
    public static final LocalDateTime DEFAULT_START = LocalDateTime.of(2026, 11, 25, 5, 0);

    /** 원본과 {@link #withZone}으로 만든 시계가 함께 쓰는 지금 시각. */
    private final AtomicReference<Instant> now;

    private final ZoneId zone;

    /** {@link #DEFAULT_START}에서 시작한다. */
    public MutableClock() {
        this(DEFAULT_START);
    }

    /** 주어진 KST 날짜·시각에서 시작한다. */
    public MutableClock(LocalDateTime kst) {
        this(toInstant(kst));
    }

    /** 주어진 시각에서 시작한다. */
    public MutableClock(Instant start) {
        this(new AtomicReference<>(Objects.requireNonNull(start, "start")), CoreConfiguration.ZONE);
    }

    private MutableClock(AtomicReference<Instant> now, ZoneId zone) {
        this.now = now;
        this.zone = Objects.requireNonNull(zone, "zone");
    }

    /** {@link #DEFAULT_START}로 되돌린다. */
    public void reset() {
        set(DEFAULT_START);
    }

    public void set(Instant instant) {
        now.set(Objects.requireNonNull(instant, "instant"));
    }

    /** KST 날짜·시각으로 맞춘다. */
    public void set(LocalDateTime kst) {
        set(toInstant(kst));
    }

    /** KST 날짜·시각으로 맞춘다. */
    public void set(LocalDate date, LocalTime time) {
        set(LocalDateTime.of(date, time));
    }

    public void advance(Duration duration) {
        Objects.requireNonNull(duration, "duration");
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

    /** 시간대만 바꾼 시계. 같은 원본 시각을 함께 쓰므로 이후의 {@code set()}·{@code advance()}가 양쪽에 보인다. */
    @Override
    public MutableClock withZone(ZoneId zone) {
        return zone.equals(this.zone) ? this : new MutableClock(now, zone);
    }

    private static Instant toInstant(LocalDateTime kst) {
        return kst.atZone(CoreConfiguration.ZONE).toInstant();
    }
}
