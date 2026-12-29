package com.gitjoop.core.ops;

import com.gitjoop.core.config.CoreConfiguration;
import com.gitjoop.core.log.LogSafe;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.ReentrantLock;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

@Service
public class DailyOpsStats {

    static final Duration LOCK_WAIT = Duration.ofSeconds(3);
    static final Duration WRITE_TIMEOUT = Duration.ofSeconds(2);

    private static final Logger log = LoggerFactory.getLogger(DailyOpsStats.class);

    private final DailyOpsStatRepository stats;
    private final Clock clock;
    private final TransactionTemplate tx;
    private final ReentrantLock writing = new ReentrantLock();

    public DailyOpsStats(DailyOpsStatRepository stats, PlatformTransactionManager transactionManager, Clock clock) {
        this.stats = stats;
        this.clock = clock;
        this.tx = new TransactionTemplate(transactionManager);
        this.tx.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        this.tx.setTimeout(Math.toIntExact(WRITE_TIMEOUT.toSeconds()));
    }

    public void subscriberActivated(Instant activatedAt) {
        afterCommit("새 구독", () -> add(dateOf(activatedAt), 1, 0));
    }

    public void activeSubscriberDeleted(Instant deletedAt) {
        afterCommit("해지", () -> add(dateOf(deletedAt), 0, 1));
    }

    public void sendFinished(LocalDate runDate, int failures) {
        afterCommit("발송 실패", () -> {
            if (runDate.equals(today())) {
                stats.addToday(runDate, 0, 0);
            }
            stats.updateSendFailures(runDate, failures);
        });
    }

    public void refreshToday() {
        afterCommit("오늘 행", () -> stats.addToday(today(), 0, 0));
    }

    public void emptySearchFound() {
        try {
            tx.executeWithoutResult(status -> stats.addEmptySearch(today()));
        } catch (RuntimeException e) {
            log.warn("하루 운영 숫자를 적지 못함({}): {}", "결과 없는 검색", LogSafe.describe(e));
        }
    }

    private void add(LocalDate date, int joined, int left) {
        if (date.equals(today())) {
            stats.addToday(date, joined, left);
        } else {
            stats.addIfPresent(date, joined, left);
        }
    }

    private void afterCommit(String what, Runnable write) {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    writeSafely(what, write);
                }
            });
        } else {
            writeSafely(what, write);
        }
    }

    private void writeSafely(String what, Runnable write) {
        try {
            if (!writing.tryLock() && !writing.tryLock(LOCK_WAIT.toMillis(), TimeUnit.MILLISECONDS)) {
                log.warn("하루 운영 숫자를 적지 못함({}): 앞선 기록이 {}초 안에 끝나지 않음", what, LOCK_WAIT.toSeconds());
                return;
            }
            try {
                tx.executeWithoutResult(status -> write.run());
            } finally {
                writing.unlock();
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            log.warn("하루 운영 숫자를 적지 못함({}): {}", what, LogSafe.describe(e));
        } catch (RuntimeException e) {
            log.warn("하루 운영 숫자를 적지 못함({}): {}", what, LogSafe.describe(e));
        }
    }

    private LocalDate today() {
        return dateOf(clock.instant());
    }

    private static LocalDate dateOf(Instant instant) {
        return LocalDate.ofInstant(instant, CoreConfiguration.ZONE);
    }
}
