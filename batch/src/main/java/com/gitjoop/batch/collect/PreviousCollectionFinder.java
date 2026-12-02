package com.gitjoop.batch.collect;

import com.gitjoop.core.trending.TrendingSnapshot;
import com.gitjoop.core.trending.TrendingSnapshotRepository;
import java.time.LocalDate;
import java.util.Optional;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * "직전 수집" 조회 (planning/03 §3.1, 02-architecture.md §4.1).
 * 직전 수집 = 주어진 날짜보다 이전 날짜의 가장 최근 <b>성공</b> 스냅샷. 실패한 스냅샷은 나오지 않는다 (F-015).
 * 조회는 {@link TrendingSnapshotRepository#findLatestSuccessBefore}가 한다(02-architecture.md §3 조회의 자리).
 */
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
