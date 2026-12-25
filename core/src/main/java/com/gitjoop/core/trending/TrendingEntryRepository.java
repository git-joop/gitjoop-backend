package com.gitjoop.core.trending;

import com.gitjoop.core.repo.Repo;
import com.gitjoop.core.run.DailyRun;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface TrendingEntryRepository extends JpaRepository<TrendingEntry, Long> {

    List<TrendingEntry> findBySnapshotOrderByRankAsc(TrendingSnapshot snapshot);

    @Query("select e from TrendingEntry e where e.snapshot.run = :run"
            + " and e.snapshot.period = com.gitjoop.core.trending.TrendingPeriod.DAILY")
    List<TrendingEntry> findOfRun(@Param("run") DailyRun run);

    @Query("select e from TrendingEntry e where e.snapshot.run = :run and e.repo = :repo"
            + " and e.snapshot.period = com.gitjoop.core.trending.TrendingPeriod.DAILY")
    List<TrendingEntry> findOfRunForRepo(@Param("run") DailyRun run, @Param("repo") Repo repo);

    @Query("select distinct new com.gitjoop.core.trending.RankedDay(e.repo.id, e.snapshot.run.runDate)"
            + " from TrendingEntry e where e.repo.id in :repoIds and e.snapshot.success = true"
            + " and e.snapshot.run.runDate < :before and e.rank <= :maxRank"
            + " and e.snapshot.period = com.gitjoop.core.trending.TrendingPeriod.DAILY")
    List<RankedDay> findRankedDaysBefore(
            @Param("repoIds") Collection<Long> repoIds,
            @Param("before") LocalDate before,
            @Param("maxRank") int maxRank);

    @Query("select r from Repo r where exists (select 1 from TrendingEntry e where e.repo = r"
            + " and e.snapshot.success = true and e.snapshot.run.runDate >= :since) order by r.id")
    List<Repo> findReposListedSince(@Param("since") LocalDate since);

    default Optional<String> findFirstRankFullName(DailyRun run) {
        return findFullNamesOfRank1(run, Limit.of(1)).stream().findFirst();
    }

    @Query("select e.repo.fullName from TrendingEntry e where e.snapshot.run = :run and e.rank = 1"
            + " and e.snapshot.period = com.gitjoop.core.trending.TrendingPeriod.DAILY order by e.id")
    List<String> findFullNamesOfRank1(@Param("run") DailyRun run, Limit limit);
}
