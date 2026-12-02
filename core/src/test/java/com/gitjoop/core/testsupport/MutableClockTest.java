package com.gitjoop.core.testsupport;

import static org.assertj.core.api.Assertions.assertThat;

import com.gitjoop.core.config.CoreConfiguration;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.Test;

/** TE-010 수용 기준: 공용 테스트 시계. */
class MutableClockTest {

    @Test
    void withZone_UTC로_만든_시계도_원본에_set한_시각을_따른다() {
        MutableClock clock = new MutableClock();
        Clock utc = clock.withZone(ZoneOffset.UTC);

        clock.set(LocalDateTime.of(2026, 12, 1, 7, 50));

        assertThat(utc.getZone()).isEqualTo(ZoneOffset.UTC);
        assertThat(utc.instant()).isEqualTo(Instant.parse("2026-11-30T22:50:00Z"));
        assertThat(LocalDateTime.now(utc)).isEqualTo(LocalDateTime.of(2026, 11, 30, 22, 50));

        clock.advance(Duration.ofMinutes(15));
        assertThat(utc.instant()).isEqualTo(Instant.parse("2026-11-30T23:05:00Z"));

        clock.reset();
        assertThat(utc.instant()).isEqualTo(clock.instant());
    }

    @Test
    void withZone을_거듭해도_같은_원본_시각을_따르고_KST로_돌아오면_KST_날짜를_준다() {
        MutableClock clock = new MutableClock();
        Clock back = clock.withZone(ZoneOffset.UTC).withZone(CoreConfiguration.ZONE);

        clock.set(LocalDate.of(2026, 12, 1), LocalTime.of(0, 30)); // UTC로는 11/30

        assertThat(LocalDate.now(back)).isEqualTo(LocalDate.of(2026, 12, 1));
        assertThat(back.instant()).isEqualTo(clock.instant());
    }

    @Test
    void 기본_시간대는_Asia_Seoul이고_기본_시작_시각은_DEFAULT_START다() {
        MutableClock clock = new MutableClock();

        assertThat(clock.getZone()).isEqualTo(CoreConfiguration.ZONE);
        assertThat(LocalDateTime.now(clock)).isEqualTo(MutableClock.DEFAULT_START);
        assertThat(clock.today()).isEqualTo(MutableClock.DEFAULT_START.toLocalDate());
    }

    @Test
    void 시작_시각을_Instant나_KST_날짜_시각으로_정할_수_있다() {
        assertThat(new MutableClock(Instant.EPOCH).instant()).isEqualTo(Instant.EPOCH);
        assertThat(new MutableClock(LocalDateTime.of(2026, 11, 24, 9, 0)).instant())
                .isEqualTo(Instant.parse("2026-11-24T00:00:00Z"));
    }

    @Test
    void 여러_스레드가_동시에_앞으로_밀어도_잃는_값이_없다() throws Exception {
        MutableClock clock = new MutableClock(Instant.EPOCH);
        Clock utc = clock.withZone(ZoneOffset.UTC);
        int threads = 8;
        int perThread = 1_000;
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        try {
            List<Future<?>> futures = new ArrayList<>();
            for (int t = 0; t < threads; t++) {
                futures.add(pool.submit(() -> {
                    start.await();
                    for (int i = 0; i < perThread; i++) {
                        clock.advance(Duration.ofSeconds(1));
                    }
                    return null;
                }));
            }
            start.countDown();
            for (Future<?> future : futures) {
                future.get();
            }
        } finally {
            pool.shutdownNow();
        }

        assertThat(utc.instant()).isEqualTo(Instant.EPOCH.plusSeconds((long) threads * perThread));
    }
}
