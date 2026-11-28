package com.gitjoop.core.trending;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface TrendingEntryRepository extends JpaRepository<TrendingEntry, Long> {

    List<TrendingEntry> findBySnapshotOrderByRankAsc(TrendingSnapshot snapshot);
}
