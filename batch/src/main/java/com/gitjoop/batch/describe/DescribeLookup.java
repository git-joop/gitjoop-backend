package com.gitjoop.batch.describe;

import com.gitjoop.core.describe.DescriptionCallKind;
import com.gitjoop.core.describe.RepoDescription;
import com.gitjoop.core.describe.RepoDescriptionCall;
import com.gitjoop.core.describe.RepoDescriptionCallRepository;
import com.gitjoop.core.describe.RepoDescriptionContent;
import com.gitjoop.core.describe.RepoDescriptionRepository;
import com.gitjoop.core.describe.RepoDescriptionRepository.RetryTarget;
import com.gitjoop.core.repo.Repo;
import com.gitjoop.core.repo.RepoDetailSnapshot;
import com.gitjoop.core.repo.RepoDetailSnapshotRepository;
import com.gitjoop.core.repo.RepoRepository;
import com.gitjoop.core.run.DailyRunRepository;
import java.time.LocalDate;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import org.springframework.transaction.support.TransactionTemplate;

final class DescribeLookup {

    private final RepoRepository repos;
    private final DailyRunRepository runs;
    private final RepoDetailSnapshotRepository snapshots;
    private final RepoDescriptionRepository descriptions;
    private final RepoDescriptionCallRepository calls;
    private final TransactionTemplate tx;

    DescribeLookup(
            RepoRepository repos,
            DailyRunRepository runs,
            RepoDetailSnapshotRepository snapshots,
            RepoDescriptionRepository descriptions,
            RepoDescriptionCallRepository calls,
            TransactionTemplate tx) {
        this.repos = repos;
        this.runs = runs;
        this.snapshots = snapshots;
        this.descriptions = descriptions;
        this.calls = calls;
        this.tx = tx;
    }

    Optional<Long> repoId(String fullName) {
        return Objects.requireNonNull(
                tx.execute(status -> repos.findByFullName(fullName).map(Repo::getId)));
    }

    List<Long> toCreate(LocalDate since) {
        return Objects.requireNonNull(tx.execute(status -> descriptions.findRepoIdsToCreate(since)));
    }

    List<Long> toJudge(LocalDate today) {
        return Objects.requireNonNull(tx.execute(status -> descriptions.findRepoIdsToJudge(today)));
    }

    List<RetryTarget> toRetry(LocalDate today) {
        return Objects.requireNonNull(tx.execute(status -> descriptions.findRetryTargets(today, today.minusDays(1))));
    }

    boolean calledOn(long repoId, LocalDate today) {
        return Boolean.TRUE.equals(tx.execute(status -> calls.existsByRepoIdAndCallDate(repoId, today)));
    }

    Optional<RepoDescriptionCall> lastScheduledCall(long repoId) {
        return Objects.requireNonNull(tx.execute(
                status -> calls.findFirstByRepoIdAndKindNotOrderByIdDesc(repoId, DescriptionCallKind.ADMIN)));
    }

    Optional<RepoDescriptionContent> currentContent(long repoId) {
        return Objects.requireNonNull(
                tx.execute(status -> descriptions.findCurrent(repoId).map(RepoDescription::content)));
    }

    CurrentDescription current(long repoId) {
        return Objects.requireNonNull(tx.execute(status -> {
            RepoDescription current = descriptions.findCurrent(repoId).orElseThrow();
            String base = snapshots
                    .findById(current.getSourceSnapshotId())
                    .map(RepoDetailSnapshot::getReadme)
                    .orElse("");
            return new CurrentDescription(
                    Objects.requireNonNull(current.getId()),
                    current.content(),
                    Objects.requireNonNullElse(base, ""),
                    current.getNoImpactReadmeHash());
        }));
    }

    String baseReadme(long repoId) {
        return Objects.requireNonNull(tx.execute(status -> descriptions
                .findCurrent(repoId)
                .flatMap(d -> snapshots.findById(d.getSourceSnapshotId()))
                .map(RepoDetailSnapshot::getReadme)
                .orElse("")));
    }

    Optional<DescribeSource> latestSource(long repoId, LocalDate today) {
        return Objects.requireNonNull(tx.execute(status -> snapshots
                .findLatestSuccessWithReadmeBefore(repoId, today.plusDays(1))
                .map(DescribeSource::of)));
    }

    Optional<DescribeSource> todaySource(long repoId, LocalDate today) {
        return Objects.requireNonNull(tx.execute(status -> runs.findByRunDate(today)
                .flatMap(run -> repos.findById(repoId).flatMap(repo -> snapshots.findByRepoAndRun(repo, run)))
                .filter(s -> s.isSuccess() && s.getReadme() != null)
                .map(DescribeSource::of)));
    }
}
