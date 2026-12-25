package com.gitjoop.batch.collect;

import com.gitjoop.core.run.DailyRun;
import com.gitjoop.core.run.DailyRunRepository;
import com.gitjoop.core.trending.TrendingPeriod;
import com.gitjoop.core.trending.TrendingSnapshot;
import com.gitjoop.core.trending.TrendingSnapshotRepository;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.CancellationException;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

@Component
public class TrendingCollectStep implements CollectStep {

    private static final Logger log = LoggerFactory.getLogger(TrendingCollectStep.class);

    private final TrendingClient client;
    private final DailyRunRepository runs;
    private final TrendingSnapshotRepository snapshots;
    private final TrendingListWriter writer;
    private final WeeklyTrendingCollector weekly;
    private final PreviousCollectionFinder previousCollection;
    private final Clock clock;
    private final TransactionTemplate tx;

    public TrendingCollectStep(
            TrendingClient client,
            DailyRunRepository runs,
            TrendingSnapshotRepository snapshots,
            TrendingListWriter writer,
            WeeklyTrendingCollector weekly,
            PreviousCollectionFinder previousCollection,
            Clock clock,
            PlatformTransactionManager transactionManager) {
        this.client = client;
        this.runs = runs;
        this.snapshots = snapshots;
        this.writer = writer;
        this.weekly = weekly;
        this.previousCollection = previousCollection;
        this.clock = clock;
        this.tx = new TransactionTemplate(transactionManager);
    }

    @Override
    public Result run(long runId) {
        DailyRun run = runs.findById(runId).orElseThrow(() -> new IllegalArgumentException("daily_run이 없음: " + runId));
        Result result = collectDaily(run);
        weekly.collect(run);
        return result;
    }

    private Result collectDaily(DailyRun run) {
        Optional<TrendingSnapshot> existing = snapshots.findByRun(run);
        if (existing.isPresent()) {
            log.info(
                    "수집 건너뜀: {} 이미 수집함 (success={})",
                    run.getRunDate(),
                    existing.get().isSuccess());
            return existing.get().isSuccess() ? Result.SUCCESS : Result.FAILED;
        }

        List<TrendingItem> items;
        String failure;
        try {
            items = client.fetchDaily(run.getRunDate());
            failure = TrendingValidator.failureReason(items).orElse(null);
        } catch (RuntimeException e) {
            if (Thread.currentThread().isInterrupted()) {
                CancellationException cancelled = new CancellationException("수집 단계가 인터럽트되어 중단됨: " + run.getRunDate());
                cancelled.initCause(e);
                throw cancelled;
            }
            items = List.of();
            failure = "네트워크 오류: " + e.getMessage();
        }

        Result result = save(Objects.requireNonNull(run.getId()), items, failure);
        if (result == Result.SUCCESS) {
            log.info("수집 성공: {} 레포 {}개", run.getRunDate(), items.size());
        } else {
            log.warn("수집 실패: {} {}", run.getRunDate(), failure);
        }
        return result;
    }

    private Result save(long runId, List<TrendingItem> items, @Nullable String failure) {
        return tx.execute(status -> {
            DailyRun run = runs.findById(runId).orElseThrow();
            Instant now = clock.instant();
            if (failure != null) {
                writer.saveFailure(run, TrendingPeriod.DAILY, items.size(), failure, now);
                return Result.FAILED;
            }
            writer.saveSuccess(run, TrendingPeriod.DAILY, items, now);
            previousCollection.findBefore(run.getRunDate()).ifPresent(previous -> {
                run.setPreviousSuccessRunDate(previous.getRun().getRunDate());
                run.setUpdatedAt(now);
            });
            return Result.SUCCESS;
        });
    }
}
