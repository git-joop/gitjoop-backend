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

    Optional<RepoDetailSnapshot> findByRepoAndRun(Repo repo, DailyRun run);

    List<RepoDetailSnapshot> findByRun(DailyRun run);

    default Optional<RepoDetailSnapshot> findLatestSuccessBefore(long repoId, LocalDate runDate) {
        return findSuccessBefore(repoId, runDate, Limit.of(1)).stream().findFirst();
    }

    @Query("select s from RepoDetailSnapshot s join fetch s.run r"
            + " where s.repo.id = :repoId and s.success = true and r.runDate < :runDate order by r.runDate desc")
    List<RepoDetailSnapshot> findSuccessBefore(
            @Param("repoId") long repoId, @Param("runDate") LocalDate runDate, Limit limit);

    default Optional<RepoDetailSnapshot> findLatestSuccessWithReadmeBefore(long repoId, LocalDate runDate) {
        return findSuccessWithReadmeBefore(repoId, runDate, Limit.of(1)).stream()
                .findFirst();
    }

    @Query("select s from RepoDetailSnapshot s join fetch s.run r"
            + " where s.repo.id = :repoId and s.success = true and s.readme is not null and r.runDate < :runDate"
            + " order by r.runDate desc")
    List<RepoDetailSnapshot> findSuccessWithReadmeBefore(
            @Param("repoId") long repoId, @Param("runDate") LocalDate runDate, Limit limit);
}
