package com.gitjoop.batch.collect;

import com.gitjoop.core.repo.Repo;
import com.gitjoop.core.repo.RepoRepository;
import com.gitjoop.core.run.DailyRun;
import com.gitjoop.core.run.DailyRunRepository;
import com.gitjoop.core.trending.TrendingEntry;
import com.gitjoop.core.trending.TrendingEntryRepository;
import com.gitjoop.core.trending.TrendingSnapshot;
import com.gitjoop.core.trending.TrendingSnapshotRepository;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CancellationException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * 1단계 수집 (02-architecture.md §2.3, F-014, F-015).
 * <ul>
 *   <li>Trending을 1번 받고 다시 시도하지 않는다 (F-016). 네트워크 오류도 실패다.</li>
 *   <li>성공이면 스냅샷과 목록 전체(순위, owner/name, 설명, 언어, 총 스타, 오늘 스타)를 저장하고,
 *       처음 보는 레포는 {@code repository} 행을 만든다. {@code daily_run.previous_success_run_date}도 채운다.</li>
 *   <li>실패면 {@code success = false}와 실패 이유만 있는 스냅샷을 남긴다. 항목·레포 행은 만들지 않는다.</li>
 *   <li>요청 도중 스레드가 인터럽트되면(앱 종료) 네트워크 오류로 보지 않는다. 스냅샷을 만들지 않고
 *       {@link CancellationException}을 던진다(인터럽트 표시는 그대로, 02-architecture.md §2.3 단계 도중 중단).</li>
 *   <li>같은 run에 스냅샷이 이미 있으면 다시 받지 않고 그 결과를 돌려준다(재실행 멱등, F-006).</li>
 * </ul>
 * {@code daily_run} 상태 전이(COLLECT_FAILED 등)와 운영자 알림은 스케줄러(BE-012)가 이 결과로 한다.
 */
@Component
public class TrendingCollectStep implements CollectStep {

    private static final Logger log = LoggerFactory.getLogger(TrendingCollectStep.class);

    private final TrendingClient client;
    private final DailyRunRepository runs;
    private final TrendingSnapshotRepository snapshots;
    private final TrendingEntryRepository entries;
    private final RepoRepository repos;
    private final PreviousCollectionFinder previousCollection;
    private final Clock clock;
    private final TransactionTemplate tx;

    public TrendingCollectStep(
            TrendingClient client,
            DailyRunRepository runs,
            TrendingSnapshotRepository snapshots,
            TrendingEntryRepository entries,
            RepoRepository repos,
            PreviousCollectionFinder previousCollection,
            Clock clock,
            PlatformTransactionManager transactionManager) {
        this.client = client;
        this.runs = runs;
        this.snapshots = snapshots;
        this.entries = entries;
        this.repos = repos;
        this.previousCollection = previousCollection;
        this.clock = clock;
        this.tx = new TransactionTemplate(transactionManager);
    }

    @Override
    public Result run(long runId) {
        DailyRun run = runs.findById(runId).orElseThrow(() -> new IllegalArgumentException("daily_run이 없음: " + runId));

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

        Result result = save(runId, items, failure);
        if (result == Result.SUCCESS) {
            log.info("수집 성공: {} 레포 {}개", run.getRunDate(), items.size());
        } else {
            log.warn("수집 실패: {} {}", run.getRunDate(), failure);
        }
        return result;
    }

    private Result save(long runId, List<TrendingItem> items, String failure) {
        return tx.execute(status -> {
            DailyRun run = runs.findById(runId).orElseThrow();
            Instant now = clock.instant();
            TrendingSnapshot snapshot = new TrendingSnapshot(run, failure == null, items.size(), now);
            if (failure != null) {
                snapshot.setFailureReason(failure);
                snapshots.save(snapshot);
                return Result.FAILED;
            }
            snapshots.save(snapshot);
            for (TrendingItem item : items) {
                Repo repo = findOrCreate(item.fullName(), run, now);
                entries.save(new TrendingEntry(
                        snapshot,
                        repo,
                        item.rank(),
                        item.description(),
                        item.language(),
                        item.totalStars(),
                        item.todayStars()));
            }
            previousCollection.findBefore(run.getRunDate()).ifPresent(previous -> {
                run.setPreviousSuccessRunDate(previous.getRun().getRunDate());
                run.setUpdatedAt(now);
            });
            return Result.SUCCESS;
        });
    }

    private Repo findOrCreate(String fullName, DailyRun run, Instant now) {
        return repos.findByFullName(fullName).orElseGet(() -> {
            int slash = fullName.indexOf('/');
            return repos.save(
                    new Repo(fullName.substring(0, slash), fullName.substring(slash + 1), run.getRunDate(), now));
        });
    }
}
