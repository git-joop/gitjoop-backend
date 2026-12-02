package com.gitjoop.core.trending;

import com.gitjoop.core.repo.Repo;
import com.gitjoop.core.run.DailyRun;
import com.gitjoop.core.run.DailyRunRepository;
import com.gitjoop.core.run.DailyRunStatus;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface TrendingEntryRepository extends JpaRepository<TrendingEntry, Long> {

    List<TrendingEntry> findBySnapshotOrderByRankAsc(TrendingSnapshot snapshot);

    /** 그날 Trending 행 전부(순서 없음). */
    @Query("select e from TrendingEntry e where e.snapshot.run = :run")
    List<TrendingEntry> findOfRun(@Param("run") DailyRun run);

    /** 그날 Trending 행 중 {@code repo}의 것. */
    @Query("select e from TrendingEntry e where e.snapshot.run = :run and e.repo = :repo")
    List<TrendingEntry> findOfRunForRepo(@Param("run") DailyRun run, @Param("repo") Repo repo);

    /** 그날 Trending 1위 레포 이름. 수집 값이 없으면 빈 값. */
    default Optional<String> findFirstRankFullName(DailyRun run) {
        return findFullNamesOfRank1(run, Limit.of(1)).stream().findFirst();
    }

    /** {@link #findFirstRankFullName}이 쓴다. */
    @Query("select e.repo.fullName from TrendingEntry e where e.snapshot.run = :run and e.rank = 1 order by e.id")
    List<String> findFullNamesOfRank1(@Param("run") DailyRun run, Limit limit);

    /** 공개된 날의 Trending 행 중 가장 최근 날의 {@code repo} 총 스타(W10). 없으면 빈 값. */
    default Optional<Integer> findLatestPublicTotalStars(Repo repo) {
        return findTotalStarsByRunStatus(repo, DailyRunRepository.PUBLIC_STATUS, Limit.of(1)).stream().findFirst();
    }

    /** {@link #findLatestPublicTotalStars}가 쓴다. 날짜 최신순. */
    @Query("select e.totalStars from TrendingEntry e join e.snapshot s join s.run r"
            + " where e.repo = :repo and r.status = :status order by r.runDate desc, e.id desc")
    List<Integer> findTotalStarsByRunStatus(@Param("repo") Repo repo, @Param("status") DailyRunStatus status,
                                            Limit limit);
}
