package com.gitjoop.batch.schedule;

import com.gitjoop.batch.schedule.DailyBatchRunner.LockOwner;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Supplier;
import org.jspecify.annotations.Nullable;

final class DailyRunLocks {

    private final Map<LocalDate, LockOwner> locks = new HashMap<>();

    boolean tryLock(LocalDate runDate, LockOwner owner) {
        synchronized (locks) {
            return locks.putIfAbsent(runDate, owner) == null;
        }
    }

    void unlock(LocalDate runDate, LockOwner owner) {
        synchronized (locks) {
            locks.remove(runDate, owner);
        }
    }

    Set<LocalDate> runningDates() {
        synchronized (locks) {
            return Set.copyOf(locks.keySet());
        }
    }

    @Nullable LockOwner owner(LocalDate runDate) {
        synchronized (locks) {
            return locks.get(runDate);
        }
    }

    <T> Optional<T> unlessHeldBy(LocalDate runDate, LockOwner owner, Supplier<Optional<T>> action) {
        synchronized (locks) {
            if (locks.get(runDate) == owner) {
                return Optional.empty();
            }
            return action.get();
        }
    }
}
