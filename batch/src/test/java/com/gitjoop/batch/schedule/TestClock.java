package com.gitjoop.batch.schedule;

import com.gitjoop.core.config.CoreConfiguration;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;

/** 테스트에서 바꿀 수 있는 KST 시계. */
class TestClock extends Clock {

    private volatile Instant now = Instant.EPOCH;

    void set(LocalDate date, String time) {
        now = date.atTime(LocalTime.parse(time)).atZone(CoreConfiguration.ZONE).toInstant();
    }

    @Override
    public ZoneId getZone() {
        return CoreConfiguration.ZONE;
    }

    @Override
    public Clock withZone(ZoneId zone) {
        return Clock.fixed(now, zone);
    }

    @Override
    public Instant instant() {
        return now;
    }
}
