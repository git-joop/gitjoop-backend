package com.gitjoop.batch.collect;

import com.gitjoop.core.trending.TrendingSnapshot;
import com.gitjoop.core.trending.TrendingSnapshotRepository;
import java.time.LocalDate;
import java.util.Optional;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
public class PreviousCollectionFinder {

    private final TrendingSnapshotRepository snapshots;

    public PreviousCollectionFinder(TrendingSnapshotRepository snapshots) {
        this.snapshots = snapshots;
    }

    @Transactional(readOnly = true)
    public Optional<TrendingSnapshot> findBefore(LocalDate runDate) {
        return snapshots.findLatestSuccessBefore(runDate);
    }
}
