package com.gitjoop.core.trending;

import com.gitjoop.core.run.DailyRun;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface TrendingSnapshotRepository extends JpaRepository<TrendingSnapshot, Long> {

    Optional<TrendingSnapshot> findByRun(DailyRun run);
}
