package com.gitjoop.core.repo;

import com.gitjoop.core.run.DailyRun;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface RepoDetailSnapshotRepository extends JpaRepository<RepoDetailSnapshot, Long> {

    /** 그날 그 레포의 상세 수집 기록. (레포, 날)마다 하나다. */
    Optional<RepoDetailSnapshot> findByRepoAndRun(Repo repo, DailyRun run);

    /** 그날 상세 수집 기록 전부(관리 페이지 A2, F-036). 레포는 함께 읽지 않는다(레포 id만 씀). */
    List<RepoDetailSnapshot> findByRun(DailyRun run);

    /** 직전 상세 수집: 그 레포의 성공한 상세 수집 중 {@code run_date < runDate}인 최신 행(날 함께). */
    default Optional<RepoDetailSnapshot> findLatestSuccessBefore(long repoId, LocalDate runDate) {
        return findSuccessBefore(repoId, runDate, Limit.of(1)).stream().findFirst();
    }

    /** {@link #findLatestSuccessBefore}가 쓴다. 날짜 최신순. */
    @Query("select s from RepoDetailSnapshot s join fetch s.run r"
            + " where s.repo.id = :repoId and s.success = true and r.runDate < :runDate order by r.runDate desc")
    List<RepoDetailSnapshot> findSuccessBefore(@Param("repoId") long repoId, @Param("runDate") LocalDate runDate,
                                               Limit limit);

    /** README·CHANGELOG 비교 기준: README가 있는 직전 성공 상세 수집(날 함께). */
    default Optional<RepoDetailSnapshot> findLatestSuccessWithReadmeBefore(long repoId, LocalDate runDate) {
        return findSuccessWithReadmeBefore(repoId, runDate, Limit.of(1)).stream().findFirst();
    }

    /** {@link #findLatestSuccessWithReadmeBefore}가 쓴다. 날짜 최신순. */
    @Query("select s from RepoDetailSnapshot s join fetch s.run r"
            + " where s.repo.id = :repoId and s.success = true and s.readme is not null and r.runDate < :runDate"
            + " order by r.runDate desc")
    List<RepoDetailSnapshot> findSuccessWithReadmeBefore(@Param("repoId") long repoId,
                                                         @Param("runDate") LocalDate runDate, Limit limit);
}
