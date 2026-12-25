package com.gitjoop.batch.detail;

import com.gitjoop.core.intro.AnalysisStatus;
import com.gitjoop.core.intro.IntroVolume;
import com.gitjoop.core.intro.Introduction;
import com.gitjoop.core.intro.IntroductionRepository;
import com.gitjoop.core.intro.ShortReason;
import com.gitjoop.core.log.LogSafe;
import com.gitjoop.core.repo.DetailScope;
import com.gitjoop.core.repo.Release;
import com.gitjoop.core.repo.ReleaseRepository;
import com.gitjoop.core.repo.Repo;
import com.gitjoop.core.repo.RepoDetailDocument;
import com.gitjoop.core.repo.RepoDetailDocumentRepository;
import com.gitjoop.core.repo.RepoDetailSnapshot;
import com.gitjoop.core.repo.RepoDetailSnapshotRepository;
import com.gitjoop.core.repo.RepoRepository;
import com.gitjoop.core.run.DailyRun;
import com.gitjoop.core.run.DailyRunRepository;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.CancellationException;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

@Component
public class GitHubDetailStep implements DetailStep {

    private static final Logger log = LoggerFactory.getLogger(GitHubDetailStep.class);

    static final String README_MISSING = "README 없음";
    static final String UNEXPECTED_PREFIX = "예기치 못한 오류 (";

    private final GitHubClient gitHub;
    private final DetailHistory history;
    private final DailyRunRepository runs;
    private final IntroductionRepository introductions;
    private final RepoRepository repos;
    private final RepoDetailSnapshotRepository snapshots;
    private final ReleaseRepository releases;
    private final RepoDetailDocumentRepository documents;
    private final RepoDocFetcher docFetcher;
    private final TransactionTemplate tx;
    private final TransactionTemplate newTx;
    private final Clock clock;

    public GitHubDetailStep(
            GitHubClient gitHub,
            DetailHistory history,
            DailyRunRepository runs,
            IntroductionRepository introductions,
            RepoRepository repos,
            RepoDetailSnapshotRepository snapshots,
            ReleaseRepository releases,
            RepoDetailDocumentRepository documents,
            PlatformTransactionManager transactionManager,
            Clock clock) {
        this.gitHub = gitHub;
        this.history = history;
        this.runs = runs;
        this.introductions = introductions;
        this.repos = repos;
        this.snapshots = snapshots;
        this.releases = releases;
        this.documents = documents;
        this.docFetcher = new RepoDocFetcher(gitHub);
        this.tx = new TransactionTemplate(transactionManager);
        this.newTx = new TransactionTemplate(transactionManager);
        this.newTx.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        this.clock = clock;
    }

    @Override
    public void run(long runId) {
        List<Target> targets = Objects.requireNonNull(tx.execute(status -> targets(runId)));
        for (Target target : targets) {
            if (Thread.currentThread().isInterrupted()) {
                throw cancelled(target, null);
            }
            try {
                process(target);
            } catch (CancellationException e) {
                throw e;
            } catch (RuntimeException e) {
                if (Thread.currentThread().isInterrupted()) {
                    throw cancelled(target, e);
                }
                log.error(
                        "상세 수집 중 예기치 못한 오류 {}/{} (run {}), 이 레포만 실패로 둡니다",
                        target.owner(),
                        target.name(),
                        target.runId(),
                        e);
                newTx.executeWithoutResult(status -> saveUnexpectedFailure(target, e));
            }
        }
    }

    private static CancellationException cancelled(Target target, @Nullable Throwable cause) {
        CancellationException e = new CancellationException(
                "상세 수집 단계가 인터럽트되어 중단됨: " + target.runDate() + " (" + target.owner() + "/" + target.name() + "부터 남음)");
        if (cause != null) {
            e.initCause(cause);
        }
        return e;
    }

    private void saveUnexpectedFailure(Target target, RuntimeException e) {
        DailyRun run = runs.getReferenceById(target.runId());
        Repo repo = repos.findById(target.repoId()).orElseThrow();
        Introduction intro = introductions.findById(target.introId()).orElseThrow();
        RepoDetailSnapshot snapshot = new RepoDetailSnapshot(repo, run, DetailScope.FULL, false, clock.instant());
        snapshot.setFailureReason(UNEXPECTED_PREFIX + LogSafe.describe(e) + ")");
        snapshots.save(snapshot);
        markDetailFailed(intro);
    }

    private List<Target> targets(long runId) {
        DailyRun run =
                runs.findById(runId).orElseThrow(() -> new IllegalArgumentException("daily_run이 없습니다: " + runId));
        return introductions.findByRunOrderByRankAsc(run).stream()
                .filter(intro -> history.of(intro.getRepo(), run).isEmpty())
                .map(intro -> new Target(
                        Objects.requireNonNull(run.getId()),
                        run.getRunDate(),
                        Objects.requireNonNull(intro.getId()),
                        Objects.requireNonNull(intro.getRepo().getId()),
                        intro.getRepo().getOwner(),
                        intro.getRepo().getName(),
                        intro.getPlannedVolume() == IntroVolume.FULL))
                .toList();
    }

    private void process(Target target) {
        Optional<Instant> previousCutoff = tx.execute(
                status -> history.previous(target.repoId(), target.runDate()).map(DetailHistory::releaseCutoff));
        Optional<Texts> previousTexts =
                tx.execute(status -> history.previousWithReadme(target.repoId(), target.runDate())
                        .map(s -> new Texts(s.getReadme(), s.getChangelog())));

        Fetched fetched = fetch(target, Objects.requireNonNull(previousCutoff));
        tx.executeWithoutResult(status -> save(target, fetched, Objects.requireNonNull(previousTexts)));
    }

    private Fetched fetch(Target target, Optional<Instant> previousCutoff) {
        String owner = target.owner();
        String name = target.name();
        List<GitHubRelease> formal = List.of();
        try {
            formal = formalReleases(gitHub.fetchReleases(owner, name));
            GitHubRepoInfo info = gitHub.fetchRepo(owner, name);
            Optional<String> readme = gitHub.fetchReadme(owner, name);
            Optional<String> changelog = gitHub.fetchChangelog(owner, name);
            if (readme.isEmpty()) {
                return Fetched.failed(README_MISSING, formal, info, changelog.orElse(null), clock.instant());
            }
            Instant fetchedAt = clock.instant();
            List<GitHubRelease> toKeep =
                    releasesToKeep(formal, previousCutoff, DetailHistory.releaseCutoff(fetchedAt, target.runDate()));
            String newReleaseTag = previousCutoff.isPresent() && !toKeep.isEmpty()
                    ? toKeep.getFirst().tag()
                    : null;
            List<FetchedRepoDoc> docs = target.fullIntro() ? docFetcher.fetch(owner, name, readme.get()) : List.of();
            return new Fetched(
                    null, formal, toKeep, newReleaseTag, info, readme.get(), changelog.orElse(null), docs, fetchedAt);
        } catch (GitHubClientException e) {
            // 앱 종료 때 HTTP 클라이언트가 인터럽트를 GitHubClientException으로 바꿔 던진다.
            if (Thread.currentThread().isInterrupted()) {
                throw cancelled(target, e);
            }
            log.warn("상세 수집 실패 {}/{}: {}", owner, name, e.getMessage());
            return Fetched.failed(e.getMessage(), formal, null, null, clock.instant());
        }
    }

    private static List<GitHubRelease> releasesToKeep(
            List<GitHubRelease> formal, Optional<Instant> previousCutoff, Instant cutoff) {
        List<GitHubRelease> published =
                formal.stream().filter(r -> !r.publishedAt().isAfter(cutoff)).toList();
        return previousCutoff
                .map(since -> published.stream()
                        .filter(r -> r.publishedAt().isAfter(since))
                        .toList())
                .orElseGet(() -> published.stream()
                        .limit(DetailHistory.FIRST_RELEASE_COUNT)
                        .toList());
    }

    static List<GitHubRelease> formalReleases(List<GitHubRelease> all) {
        return all.stream()
                .filter(r -> !r.draft() && !r.prerelease() && r.publishedAt() != null && r.tag() != null)
                .sorted(Comparator.comparing(GitHubRelease::publishedAt).reversed())
                .toList();
    }

    private void save(Target target, Fetched fetched, Optional<Texts> previousTexts) {
        DailyRun run = runs.getReferenceById(target.runId());
        Repo repo = repos.findById(target.repoId()).orElseThrow();
        Introduction intro = introductions.findById(target.introId()).orElseThrow();

        RepoDetailSnapshot snapshot = new RepoDetailSnapshot(
                repo, run, DetailScope.FULL, fetched.failureReason() == null, fetched.fetchedAt());
        snapshot.setFailureReason(fetched.failureReason());
        snapshot.setLatestReleaseTag(
                fetched.formal().isEmpty() ? null : fetched.formal().getFirst().tag());
        snapshot.setReadme(fetched.readme());
        snapshot.setChangelog(fetched.changelog());
        if (snapshot.isSuccess() && fetched.readme() != null && previousTexts.isPresent()) {
            Texts before = previousTexts.get();
            snapshot.setReadmeDiff(TextChanges.readmeDiff(before.readme(), fetched.readme()));
            if (before.changelog() != null && fetched.changelog() != null) {
                snapshot.setChangelogAdded(TextChanges.changelogAdded(before.changelog(), fetched.changelog()));
            }
        }
        snapshots.save(snapshot);
        saveDocuments(snapshot, fetched.docs());

        if (fetched.info() != null && fetched.info().createdAt() != null) {
            repo.setGithubCreatedAt(fetched.info().createdAt());
        }
        String nodeId = fetched.info() == null ? null : fetched.info().nodeId();
        if (nodeId != null && repo.getGithubNodeId() == null) {
            repo.setGithubNodeId(nodeId);
        }
        if (snapshot.isSuccess()) {
            for (GitHubRelease r : fetched.toKeep()) {
                upsert(repo, r, fetched.fetchedAt());
            }
        }

        if (snapshot.isSuccess()) {
            intro.setNewReleaseTag(fetched.newReleaseTag());
        } else {
            markDetailFailed(intro);
        }
    }

    private void saveDocuments(RepoDetailSnapshot snapshot, List<FetchedRepoDoc> docs) {
        for (int i = 0; i < docs.size(); i++) {
            FetchedRepoDoc doc = docs.get(i);
            documents.save(new RepoDetailDocument(snapshot, i + 1, doc.kind(), doc.path(), doc.content()));
        }
    }

    private void markDetailFailed(Introduction intro) {
        boolean keepsVolume = intro.getVolume() == IntroVolume.SHORT
                || intro.getVolume() == IntroVolume.LINE
                || intro.getPlannedVolume() == IntroVolume.LINE;
        if (!keepsVolume) {
            intro.downgradeToShort(ShortReason.DETAIL_FAILED, AnalysisStatus.NOT_REQUIRED, clock.instant());
        }
    }

    private void upsert(Repo repo, GitHubRelease r, Instant now) {
        Release release = releases.findByRepoAndTag(repo, r.tag())
                .orElseGet(() -> new Release(repo, r.tag(), r.name(), r.body(), r.htmlUrl(), r.publishedAt(), now));
        release.setName(r.name());
        release.setBody(r.body());
        release.setHtmlUrl(r.htmlUrl());
        release.setPublishedAt(r.publishedAt());
        releases.save(release);
    }

    private record Target(
            long runId, LocalDate runDate, long introId, long repoId, String owner, String name, boolean fullIntro) {}

    private record Texts(@Nullable String readme, @Nullable String changelog) {}

    private record Fetched(
            @Nullable String failureReason,
            List<GitHubRelease> formal,
            List<GitHubRelease> toKeep,
            @Nullable String newReleaseTag,
            @Nullable GitHubRepoInfo info,
            @Nullable String readme,
            @Nullable String changelog,
            List<FetchedRepoDoc> docs,
            Instant fetchedAt) {

        static Fetched failed(
                @Nullable String reason,
                List<GitHubRelease> formal,
                @Nullable GitHubRepoInfo info,
                @Nullable String changelog,
                Instant at) {
            return new Fetched(
                    reason == null || reason.isBlank() ? "상세 수집 실패" : reason,
                    formal,
                    List.of(),
                    null,
                    info,
                    null,
                    changelog,
                    List.of(),
                    at);
        }
    }
}
