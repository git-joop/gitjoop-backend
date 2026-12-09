package com.gitjoop.architecture.examples;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Date;

/** B-1을 일부러 어긴 예시. 규칙 테스트가 이 클래스들을 걸러내는지 확인한다. */
public final class ClockReadingExamples {

    private ClockReadingExamples() {}

    public static class NowWithoutClock {
        LocalDate today() {
            return LocalDate.now();
        }
    }

    public static class NowWithClock {
        LocalDate today(Clock clock) {
            return LocalDate.now(clock);
        }
    }

    public static class InstantNow {
        Instant now() {
            return Instant.now();
        }
    }

    public static class OfInstant {
        LocalDate today(Clock clock) {
            return LocalDate.ofInstant(clock.instant(), ZoneId.of("Asia/Seoul"));
        }
    }

    public static class CurrentTimeMillis {
        long now() {
            return System.currentTimeMillis();
        }
    }

    public static class NewDate {
        Date now() {
            return new Date();
        }
    }

    public static class SystemClock {
        Clock clock() {
            return Clock.systemUTC();
        }
    }

    public static class NanoTime {
        long now() {
            return System.nanoTime();
        }
    }

    public static class Sleep {
        void pause() throws InterruptedException {
            Thread.sleep(1);
        }
    }
}
