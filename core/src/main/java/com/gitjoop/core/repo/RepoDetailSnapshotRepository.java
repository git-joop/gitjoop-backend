package com.gitjoop.core.repo;

import com.gitjoop.core.run.DailyRun;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface RepoDetailSnapshotRepository extends JpaRepository<RepoDetailSnapshot, Long> {

    Optional<RepoDetailSnapshot> findByRepoAndRun(Repo repo, DailyRun run);
}
