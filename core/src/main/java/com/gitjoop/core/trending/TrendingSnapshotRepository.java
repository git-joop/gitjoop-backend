package com.gitjoop.core.trending;

import com.gitjoop.core.run.DailyRun;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface TrendingSnapshotRepository extends JpaRepository<TrendingSnapshot, Long> {

    default Optional<TrendingSnapshot> findByRun(DailyRun run) {
        return findByRunAndPeriod(run, TrendingPeriod.DAILY);
    }

    Optional<TrendingSnapshot> findByRunAndPeriod(DailyRun run, TrendingPeriod period);

    default List<TrendingSnapshot> findByRunIdIn(Collection<Long> runIds) {
        return findByRunIdInAndPeriod(runIds, TrendingPeriod.DAILY);
    }

    List<TrendingSnapshot> findByRunIdInAndPeriod(Collection<Long> runIds, TrendingPeriod period);

    boolean existsByRunAndPeriod(DailyRun run, TrendingPeriod period);

    default Optional<TrendingSnapshot> findLatestSuccessBefore(LocalDate runDate) {
        return findSuccessBefore(runDate, Limit.of(1)).stream().findFirst();
    }

    @Query("select s from TrendingSnapshot s join fetch s.run r where s.success = true and r.runDate < :runDate"
            + " and s.period = com.gitjoop.core.trending.TrendingPeriod.DAILY order by r.runDate desc")
    List<TrendingSnapshot> findSuccessBefore(@Param("runDate") LocalDate runDate, Limit limit);
}
