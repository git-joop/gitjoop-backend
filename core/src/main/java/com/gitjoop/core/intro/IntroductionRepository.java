package com.gitjoop.core.intro;

import com.gitjoop.core.repo.Repo;
import com.gitjoop.core.run.DailyRun;
import com.gitjoop.core.run.DailyRunRepository;
import com.gitjoop.core.run.DailyRunStatus;
import java.math.BigDecimal;
import java.util.Collection;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface IntroductionRepository extends JpaRepository<Introduction, Long> {

    @Query("select i from Introduction i join fetch i.repo where i.run = :run order by i.rank")
    List<Introduction> findByRunOrderByRankAsc(@Param("run") DailyRun run);

    @Query("select i from Introduction i join fetch i.repo"
            + " where i.run = :run and i.analysisStatus = :status order by i.rank")
    List<Introduction> findOfRunByAnalysisStatus(@Param("run") DailyRun run, @Param("status") AnalysisStatus status);

    @Query("select sum(i.costUsd) from Introduction i where i.run.id = :runId")
    BigDecimal sumCostUsdOfRun(@Param("runId") long runId);

    @Query("select new com.gitjoop.core.intro.IntroCount(i.run.id, i.finalVolume, i.volume, i.shortReason,"
            + " count(i), sum(i.costUsd)) from Introduction i where i.run.id in :runIds"
            + " group by i.run.id, i.finalVolume, i.volume, i.shortReason")
    List<IntroCount> countByRunIds(@Param("runIds") Collection<Long> runIds);

    boolean existsByRun(DailyRun run);

    @Query("select i from Introduction i join fetch i.repo where i.run = :run and i.repo = :repo order by i.rank")
    List<Introduction> findOfRunForRepo(@Param("run") DailyRun run, @Param("repo") Repo repo);

    default List<Introduction> findPublicByRepo(Repo repo) {
        return findByRepoAndRunStatus(repo, DailyRunRepository.PUBLIC_STATUS);
    }

    @Query("select i from Introduction i join fetch i.run r where i.repo = :repo and r.status = :status"
            + " order by r.runDate desc")
    List<Introduction> findByRepoAndRunStatus(@Param("repo") Repo repo, @Param("status") DailyRunStatus status);

    default List<PublicDaySummary> findPublicDaySummaries() {
        return findDaySummariesByStatus(DailyRunRepository.PUBLIC_STATUS);
    }

    @Query("""
            select new com.gitjoop.core.intro.PublicDaySummary(
                r.runDate,
                (select count(i) from Introduction i where i.run = r),
                f.finalVolume, f.volume, f.hook, fr.owner, fr.name,
                (select e.repo.fullName from TrendingEntry e where e.snapshot.run = r and e.rank = 1))
            from DailyRun r
                left join Introduction f on f.run = r and f.id =
                    (select min(i1.id) from Introduction i1 where i1.run = r and i1.rank = 1)
                left join f.repo fr
            where r.status = :status
            order by r.runDate desc
            """)
    List<PublicDaySummary> findDaySummariesByStatus(@Param("status") DailyRunStatus status);
}
