package com.gitjoop.batch.detail;

import com.gitjoop.core.repo.Release;
import com.gitjoop.core.repo.ReleaseRepository;
import com.gitjoop.core.repo.Repo;
import com.gitjoop.core.repo.RepoDetailSnapshot;
import com.gitjoop.core.repo.RepoDetailSnapshotRepository;
import com.gitjoop.core.run.DailyRun;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import org.springframework.data.domain.Limit;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
public class DetailHistory {

    public static final int FIRST_RELEASE_COUNT = 3;

    private final RepoDetailSnapshotRepository snapshots;
    private final ReleaseRepository releases;

    public DetailHistory(RepoDetailSnapshotRepository snapshots, ReleaseRepository releases) {
        this.snapshots = snapshots;
        this.releases = releases;
    }

    @Transactional(readOnly = true)
    public Optional<RepoDetailSnapshot> previous(Repo repo, LocalDate runDate) {
        return previous(Objects.requireNonNull(repo.getId()), runDate);
    }

    Optional<RepoDetailSnapshot> previous(long repoId, LocalDate runDate) {
        return snapshots.findLatestSuccessBefore(repoId, runDate);
    }

    Optional<RepoDetailSnapshot> previousWithReadme(long repoId, LocalDate runDate) {
        return snapshots.findLatestSuccessWithReadmeBefore(repoId, runDate);
    }

    @Transactional(readOnly = true)
    public Optional<RepoDetailSnapshot> of(Repo repo, DailyRun run) {
        return snapshots.findByRepoAndRun(repo, run);
    }

    @Transactional(readOnly = true)
    public List<Release> releasesToPass(Repo repo, DailyRun run) {
        Optional<RepoDetailSnapshot> today = of(repo, run).filter(RepoDetailSnapshot::isSuccess);
        if (today.isEmpty()) {
            return List.of();
        }
        Instant until = today.get().getFetchedAt();
        return previous(repo, run.getRunDate())
                .map(previous -> releases.findPublishedBetween(repo, previous.getFetchedAt(), until))
                .orElseGet(() -> releases.findPublishedUntil(repo, until, Limit.of(FIRST_RELEASE_COUNT)));
    }
}
