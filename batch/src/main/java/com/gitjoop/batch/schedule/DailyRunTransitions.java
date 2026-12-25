package com.gitjoop.batch.schedule;

import com.gitjoop.core.delivery.DeliveryCount;
import com.gitjoop.core.delivery.DeliveryRepository;
import com.gitjoop.core.delivery.DeliveryStatus;
import com.gitjoop.core.run.DailyRun;
import com.gitjoop.core.run.DailyRunRepository;
import com.gitjoop.core.run.DailyRunStatus;
import com.gitjoop.core.trending.TrendingSnapshotRepository;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

@Component
public class DailyRunTransitions {

    private static final Set<DeliveryStatus> FINISHED_DELIVERIES = Set.of(DeliveryStatus.SENT, DeliveryStatus.FAILED);

    private final DailyRunRepository runs;
    private final TrendingSnapshotRepository snapshots;
    private final DeliveryRepository deliveries;
    private final EntityManager em;
    private final TransactionTemplate tx;

    public DailyRunTransitions(
            DailyRunRepository runs,
            TrendingSnapshotRepository snapshots,
            DeliveryRepository deliveries,
            EntityManager em,
            PlatformTransactionManager transactionManager) {
        this.runs = runs;
        this.snapshots = snapshots;
        this.deliveries = deliveries;
        this.em = em;
        this.tx = new TransactionTemplate(transactionManager);
        this.tx.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    public Optional<DailyRun> find(LocalDate runDate) {
        return tx.execute(status -> runs.findByRunDate(runDate));
    }

    public Optional<DailyRun> findById(long runId) {
        return tx.execute(status -> runs.findById(runId));
    }

    public List<DailyRun> findAllByStatus(DailyRunStatus status) {
        return tx.execute(s -> runs.findByStatusOrderByRunDateAsc(status));
    }

    public DailyRun createCollecting(LocalDate runDate, Instant now) {
        return tx.execute(status -> runs.findByRunDate(runDate).orElseGet(() -> {
            DailyRun run = new DailyRun(runDate, DailyRunStatus.COLLECTING, now);
            run.setCollectStartedAt(now);
            return runs.saveAndFlush(run);
        }));
    }

    public boolean createCollectingIfAbsent(LocalDate runDate, Instant now) {
        Boolean created = tx.execute(status -> {
            if (runs.findByRunDate(runDate).isPresent()) {
                return false;
            }
            DailyRun run = new DailyRun(runDate, DailyRunStatus.COLLECTING, now);
            run.setCollectStartedAt(now);
            runs.saveAndFlush(run);
            return true;
        });
        return Boolean.TRUE.equals(created);
    }

    public boolean createMissed(LocalDate runDate, Instant now) {
        Boolean created = tx.execute(status -> {
            if (runs.findByRunDate(runDate).isPresent()) {
                return false;
            }
            runs.saveAndFlush(new DailyRun(runDate, DailyRunStatus.MISSED, now));
            return true;
        });
        return Boolean.TRUE.equals(created);
    }

    public boolean transition(long runId, DailyRunStatus from, DailyRunStatus to, Instant now) {
        return transition(runId, Set.of(from), to, now) != null;
    }

    public @Nullable DailyRunStatus transition(long runId, Set<DailyRunStatus> from, DailyRunStatus to, Instant now) {
        return tx.execute(status -> {
                    DailyRun run = em.find(DailyRun.class, runId, LockModeType.PESSIMISTIC_WRITE);
                    if (run == null || !from.contains(run.getStatus())) {
                        return Optional.<DailyRunStatus>empty();
                    }
                    DailyRunStatus before = run.getStatus();
                    run.setStatus(to);
                    run.setUpdatedAt(now);
                    switch (to) {
                        case READY -> run.setReadyAt(now);
                        case SENDING -> run.setSendStartedAt(now);
                        case SENT -> run.setSentAt(now);
                        default -> {}
                    }
                    return Optional.of(before);
                })
                .orElse(null);
    }

    public static final Set<DailyRunStatus> REOPENABLE =
            Set.of(DailyRunStatus.COLLECT_FAILED, DailyRunStatus.MISSED, DailyRunStatus.SEND_MISSED);

    public boolean reopenFinished(long runId, Instant now) {
        Boolean reopened = tx.execute(status -> {
            DailyRun run = em.find(DailyRun.class, runId, LockModeType.PESSIMISTIC_WRITE);
            if (run == null || !REOPENABLE.contains(run.getStatus())) {
                return false;
            }
            if (run.getStatus() == DailyRunStatus.COLLECT_FAILED) {
                snapshots
                        .findByRun(run)
                        .filter(snapshot -> !snapshot.isSuccess())
                        .ifPresent(snapshots::delete);
            }
            run.setStatus(DailyRunStatus.COLLECTING);
            run.setPreview(null);
            if (run.getCollectStartedAt() == null) {
                run.setCollectStartedAt(now);
            }
            run.setUpdatedAt(now);
            return true;
        });
        return Boolean.TRUE.equals(reopened);
    }

    public enum SendFinish {
        NOT_SENDING,
        COMPLETED,
        INTERRUPTED
    }

    public SendReport finishSend(long runId, boolean stepCompleted, Instant now) {
        return tx.execute(status -> {
            DailyRun run = em.find(DailyRun.class, runId, LockModeType.PESSIMISTIC_WRITE);
            if (run == null || run.getStatus() != DailyRunStatus.SENDING) {
                return SendReport.NOT_SENDING;
            }
            List<DeliveryCount> counts = deliveries.countByRunIds(List.of(runId));
            boolean interrupted = !stepCompleted && !allFinished(counts);
            run.setStatus(DailyRunStatus.SENT);
            run.setSendInterrupted(interrupted);
            run.setSentAt(now);
            run.setUpdatedAt(now);
            return new SendReport(
                    interrupted ? SendFinish.INTERRUPTED : SendFinish.COMPLETED,
                    countOf(counts, DeliveryStatus.SENT),
                    countOf(counts, DeliveryStatus.SENDING),
                    countOf(counts, DeliveryStatus.PENDING),
                    deliveries.findFailuresOfRun(runId, DeliveryStatus.FAILED));
        });
    }

    private static boolean allFinished(List<DeliveryCount> counts) {
        return !counts.isEmpty() && counts.stream().allMatch(count -> FINISHED_DELIVERIES.contains(count.status()));
    }

    private static long countOf(List<DeliveryCount> counts, DeliveryStatus status) {
        return counts.stream()
                .filter(count -> count.status() == status)
                .mapToLong(DeliveryCount::count)
                .sum();
    }
}
