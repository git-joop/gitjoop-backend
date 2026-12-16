package com.gitjoop.batch.schedule;

import com.gitjoop.core.config.CoreConfiguration;
import com.gitjoop.core.config.GitjoopProperties;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import org.springframework.stereotype.Component;

@Component
public class BatchTimeRules {

    static final Duration START_GRACE = Duration.ofMinutes(5);

    private final Clock clock;
    private final LocalTime collectAt;
    private final LocalTime sendAt;

    public BatchTimeRules(Clock clock, GitjoopProperties properties) {
        this.clock = clock;
        this.collectAt = properties.schedule().collectAt();
        this.sendAt = properties.schedule().sendAt();
    }

    Instant now() {
        return clock.instant();
    }

    LocalDate today() {
        return LocalDate.ofInstant(clock.instant(), CoreConfiguration.ZONE);
    }

    static LocalDateTime local(Instant instant) {
        return LocalDateTime.ofInstant(instant, CoreConfiguration.ZONE);
    }

    LocalDateTime collectStart(LocalDate runDate) {
        return runDate.atTime(collectAt);
    }

    LocalDateTime collectDeadline(LocalDate runDate) {
        return collectStart(runDate).plus(START_GRACE);
    }

    LocalTime collectDeadline() {
        return collectAt.plus(START_GRACE);
    }

    LocalTime sendDeadline() {
        return sendAt.plus(START_GRACE);
    }

    boolean sendWindowClosed(LocalDate runDate, LocalDateTime now) {
        return !now.isBefore(runDate.atTime(sendAt).plus(START_GRACE));
    }

    boolean sendWindowClosed(LocalDate runDate) {
        return sendWindowClosed(runDate, local(clock.instant()));
    }

    boolean beforeSendAt(LocalDate runDate, Instant now) {
        return local(now).isBefore(runDate.atTime(sendAt));
    }
}
