package com.gitjoop.batch.schedule;

import com.gitjoop.core.run.DailyRunStatus;
import org.jspecify.annotations.Nullable;

final class StepFailureCounter {

    private @Nullable FailureStreak streak;

    private record FailureStreak(long runId, DailyRunStatus status, int count) {}

    synchronized int countFailure(long runId, DailyRunStatus status) {
        FailureStreak s = streak;
        int count = s != null && s.runId() == runId && s.status() == status ? s.count() + 1 : 1;
        streak = new FailureStreak(runId, status, count);
        return count;
    }

    synchronized void clear(long runId, DailyRunStatus status) {
        FailureStreak s = streak;
        if (s != null && s.runId() == runId && s.status() == status) {
            streak = null;
        }
    }
}
