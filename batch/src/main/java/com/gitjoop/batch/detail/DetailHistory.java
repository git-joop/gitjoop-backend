package com.gitjoop.batch.detail;

import com.gitjoop.core.config.CoreConfiguration;
import com.gitjoop.core.repo.Release;
import com.gitjoop.core.repo.ReleaseRepository;
import com.gitjoop.core.repo.Repo;
import com.gitjoop.core.repo.RepoDetailSnapshot;
import com.gitjoop.core.repo.RepoDetailSnapshotRepository;
import com.gitjoop.core.run.DailyRun;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import org.jspecify.annotations.Nullable;
import org.springframework.data.domain.Limit;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
public class DetailHistory {

    public static final int FIRST_RELEASE_COUNT = 3;

    private static final LocalTime LAST_SECOND = LocalTime.of(23, 59, 59);

    private final RepoDetailSnapshotRepository snapshots;
    private final ReleaseRepository releases;

    public DetailHistory(RepoDetailSnapshotRepository snapshots, ReleaseRepository releases) {
        this.snapshots = snapshots;
        this.releases = releases;
    }

    static Instant releaseCutoff(Instant fetchedAt, LocalDate runDate) {
        Instant endOfDay =
                runDate.atTime(LAST_SECOND).atZone(CoreConfiguration.ZONE).toInstant();
        return fetchedAt.isBefore(endOfDay) ? fetchedAt : endOfDay;
    }

    static Instant releaseCutoff(RepoDetailSnapshot snapshot) {
        return releaseCutoff(snapshot.getFetchedAt(), snapshot.getRun().getRunDate());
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
        Instant until = releaseCutoff(today.get());
        return previous(repo, run.getRunDate())
                .map(previous -> releases.findPublishedBetween(repo, releaseCutoff(previous), until))
                .orElseGet(() -> releases.findPublishedUntil(repo, until, Limit.of(FIRST_RELEASE_COUNT)));
    }

    @Transactional(readOnly = true)
    public Optional<RepoDetailSnapshot> introBase(Repo repo, LocalDate lastIntroDate) {
        return snapshots.findLatestSuccessWithReadmeBefore(
                Objects.requireNonNull(repo.getId()), lastIntroDate.plusDays(1));
    }

    @Transactional(readOnly = true)
    public ReturnChanges sinceLastIntro(Repo repo, DailyRun run, @Nullable LocalDate lastIntroDate) {
        if (lastIntroDate == null) {
            return ReturnChanges.NONE;
        }
        Optional<RepoDetailSnapshot> today = of(repo, run).filter(RepoDetailSnapshot::isSuccess);
        if (today.isEmpty() || today.get().getReadme() == null) {
            return ReturnChanges.NONE;
        }
        Optional<RepoDetailSnapshot> base = introBase(repo, lastIntroDate);
        if (base.isEmpty()) {
            return ReturnChanges.NONE;
        }
        RepoDetailSnapshot before = base.get();
        RepoDetailSnapshot after = today.get();
        String readmeDiff = TextChanges.readmeDiff(before.getReadme(), after.getReadme());
        String changelogAdded = before.getChangelog() != null && after.getChangelog() != null
                ? TextChanges.changelogAdded(before.getChangelog(), after.getChangelog())
                : null;
        return new ReturnChanges(
                readmeDiff,
                changelogAdded,
                releases.findPublishedBetween(repo, releaseCutoff(before), releaseCutoff(after)));
    }

    public record ReturnChanges(
            @Nullable String readmeDiff, @Nullable String changelogAdded, List<Release> releases) {

        public static final ReturnChanges NONE = new ReturnChanges(null, null, List.of());

        public ReturnChanges {
            releases = List.copyOf(releases);
        }

        public boolean any() {
            return readmeDiff != null || changelogAdded != null || !releases.isEmpty();
        }
    }
}
