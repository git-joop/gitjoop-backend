package com.gitjoop.batch.collect;

import com.gitjoop.core.repo.Repo;
import com.gitjoop.core.repo.RepoRepository;
import com.gitjoop.core.run.DailyRun;
import com.gitjoop.core.trending.TrendingEntry;
import com.gitjoop.core.trending.TrendingEntryRepository;
import com.gitjoop.core.trending.TrendingPeriod;
import com.gitjoop.core.trending.TrendingSnapshot;
import com.gitjoop.core.trending.TrendingSnapshotRepository;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
public class TrendingListWriter {

    private final TrendingSnapshotRepository snapshots;
    private final TrendingEntryRepository entries;
    private final RepoRepository repos;

    public TrendingListWriter(
            TrendingSnapshotRepository snapshots, TrendingEntryRepository entries, RepoRepository repos) {
        this.snapshots = snapshots;
        this.entries = entries;
        this.repos = repos;
    }

    @Transactional
    public void saveSuccess(DailyRun run, TrendingPeriod period, List<TrendingItem> items, Instant now) {
        TrendingSnapshot snapshot = snapshots.save(new TrendingSnapshot(run, period, true, items.size(), now));
        for (TrendingItem item : items) {
            Repo repo = findOrCreate(Objects.requireNonNull(item.fullName()), run, now);
            entries.save(new TrendingEntry(
                    snapshot,
                    repo,
                    item.rank(),
                    item.description(),
                    item.language(),
                    Objects.requireNonNull(item.totalStars()),
                    Objects.requireNonNull(item.todayStars())));
        }
    }

    @Transactional
    public void saveFailure(DailyRun run, TrendingPeriod period, int itemCount, String reason, Instant now) {
        TrendingSnapshot snapshot = new TrendingSnapshot(run, period, false, itemCount, now);
        snapshot.setFailureReason(reason);
        snapshots.save(snapshot);
    }

    private Repo findOrCreate(String fullName, DailyRun run, Instant now) {
        return repos.findByFullName(fullName).orElseGet(() -> {
            int slash = fullName.indexOf('/');
            return repos.save(
                    new Repo(fullName.substring(0, slash), fullName.substring(slash + 1), run.getRunDate(), now));
        });
    }
}
