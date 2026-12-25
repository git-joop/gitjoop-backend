package com.gitjoop.batch.collect;

import com.gitjoop.core.config.CoreConfiguration;
import com.gitjoop.core.log.LogSafe;
import com.gitjoop.core.run.DailyRun;
import com.gitjoop.core.trending.TrendingPeriod;
import com.gitjoop.core.trending.TrendingSnapshotRepository;
import java.time.Clock;
import java.time.LocalDate;
import java.util.List;
import java.util.concurrent.CancellationException;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

@Component
public class WeeklyTrendingCollector {

    private static final Logger log = LoggerFactory.getLogger(WeeklyTrendingCollector.class);

    private final TrendingClient client;
    private final TrendingSnapshotRepository snapshots;
    private final TrendingListWriter writer;
    private final Clock clock;

    public WeeklyTrendingCollector(
            TrendingClient client, TrendingSnapshotRepository snapshots, TrendingListWriter writer, Clock clock) {
        this.client = client;
        this.snapshots = snapshots;
        this.writer = writer;
        this.clock = clock;
    }

    public void collect(DailyRun run) throws CancellationException {
        try {
            if (isDue(run)) {
                fetchAndSave(run);
            }
        } catch (RuntimeException e) {
            if (Thread.currentThread().isInterrupted()) {
                CancellationException cancelled =
                        new CancellationException("주간 목록 수집이 인터럽트되어 중단됨: " + run.getRunDate());
                cancelled.initCause(e);
                throw cancelled;
            }
            log.error("주간 목록 수집 결과를 기록하지 못함: {} ({})", run.getRunDate(), LogSafe.describe(e));
        }
    }

    private boolean isDue(DailyRun run) {
        LocalDate today = LocalDate.ofInstant(clock.instant(), CoreConfiguration.ZONE);
        if (!run.getRunDate().equals(today)) {
            log.info("주간 목록 건너뜀: {}은(는) 오늘({})이 아님", run.getRunDate(), today);
            return false;
        }
        if (snapshots.existsByRunAndPeriod(run, TrendingPeriod.WEEKLY)) {
            log.info("주간 목록 건너뜀: {} 이미 수집함", run.getRunDate());
            return false;
        }
        return true;
    }

    private void fetchAndSave(DailyRun run) {
        List<TrendingItem> items;
        String failure;
        try {
            items = client.fetchWeekly(run.getRunDate());
            failure = TrendingValidator.failureReason(items).orElse(null);
        } catch (RuntimeException e) {
            rethrowIfInterrupted(e);
            items = List.of();
            failure = "네트워크 오류: " + e.getMessage();
        }
        if (failure == null) {
            failure = saveSuccess(run, items);
        }
        if (failure == null) {
            log.info("주간 목록 수집 성공: {} 레포 {}개", run.getRunDate(), items.size());
            return;
        }
        log.warn("주간 목록 수집 실패: {} {}", run.getRunDate(), failure);
        writer.saveFailure(run, TrendingPeriod.WEEKLY, items.size(), failure, clock.instant());
    }

    private @Nullable String saveSuccess(DailyRun run, List<TrendingItem> items) {
        try {
            writer.saveSuccess(run, TrendingPeriod.WEEKLY, items, clock.instant());
            return null;
        } catch (RuntimeException e) {
            rethrowIfInterrupted(e);
            return "저장 오류: " + LogSafe.describe(e);
        }
    }

    private static void rethrowIfInterrupted(RuntimeException e) {
        if (Thread.currentThread().isInterrupted()) {
            throw e;
        }
    }
}
