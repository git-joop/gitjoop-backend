package com.gitjoop.batch.detail;

import com.gitjoop.core.intro.AnalysisStatus;
import com.gitjoop.core.intro.Introduction;
import com.gitjoop.core.intro.IntroductionRepository;
import com.gitjoop.core.intro.IntroVolume;
import com.gitjoop.core.intro.ShortReason;
import com.gitjoop.core.repo.DetailScope;
import com.gitjoop.core.repo.Release;
import com.gitjoop.core.repo.ReleaseRepository;
import com.gitjoop.core.repo.Repo;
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
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * 3단계 상세 수집·변화 계산 (02-architecture.md §2.3, F-019, F-021, F-022, F-024).
 *
 * <ul>
 *   <li>대상 = 그날 소개 행이 있는 레포 전부. 분량과 상관없이 범위 {@link DetailScope#FULL}(기본 정보·README·루트
 *       CHANGELOG·릴리스)로 수집한다. 누구를 수집할지 스스로 고르지 않는다 (02-architecture.md §2.5, §2.6).
 *   <li>릴리스는 정식 릴리스만(draft·pre-release 제외). 새 릴리스 = 직전 상세 수집 시각 이후 발행. 기록이 없으면 최근 3개.
 *   <li>README·CHANGELOG는 README를 받은 직전 상세 수집과 비교해 바뀐 부분·추가분을 저장한다.
 *   <li>상세 수집이 실패하면(README 없음·GitHub 오류) 짧은 소개(사유 {@link ShortReason#DETAIL_FAILED}).
 *       CHANGELOG가 없는 것은 정상. 성공하면 소개 행의 분량은 바꾸지 않는다.
 * </ul>
 *
 * <p>GitHub 요청은 트랜잭션 밖에서 하고, 레포마다 결과(상세 수집 기록·릴리스·소개 행)를 한 트랜잭션으로 저장한다.
 * 다시 실행하면 그날 상세 수집 기록이 이미 있는 레포는 건너뛴다.
 * {@code daily_run} 상태 전이는 스케줄러(BE-012)가 한다.
 */
@Component
public class GitHubDetailStep implements DetailStep {

    private static final Logger log = LoggerFactory.getLogger(GitHubDetailStep.class);

    static final String README_MISSING = "README 없음";

    private final GitHubClient gitHub;
    private final DetailHistory history;
    private final DailyRunRepository runs;
    private final IntroductionRepository introductions;
    private final RepoRepository repos;
    private final RepoDetailSnapshotRepository snapshots;
    private final ReleaseRepository releases;
    private final TransactionTemplate tx;
    private final Clock clock;

    public GitHubDetailStep(GitHubClient gitHub, DetailHistory history, DailyRunRepository runs,
                            IntroductionRepository introductions, RepoRepository repos,
                            RepoDetailSnapshotRepository snapshots, ReleaseRepository releases,
                            PlatformTransactionManager transactionManager, Clock clock) {
        this.gitHub = gitHub;
        this.history = history;
        this.runs = runs;
        this.introductions = introductions;
        this.repos = repos;
        this.snapshots = snapshots;
        this.releases = releases;
        this.tx = new TransactionTemplate(transactionManager);
        this.clock = clock;
    }

    @Override
    public void run(long runId) {
        List<Target> targets = Objects.requireNonNull(tx.execute(status -> targets(runId)));
        for (Target target : targets) {
            process(target);
        }
    }

    /** 그날 소개 행 중 아직 상세 수집 기록이 없는 것. */
    private List<Target> targets(long runId) {
        DailyRun run = runs.findById(runId)
                .orElseThrow(() -> new IllegalArgumentException("daily_run이 없습니다: " + runId));
        return introductions.findByRunOrderByRankAsc(run).stream()
                .filter(intro -> history.of(intro.getRepo(), run).isEmpty())
                .map(intro -> new Target(run.getId(), run.getRunDate(), intro.getId(), intro.getRepo().getId(),
                        intro.getRepo().getOwner(), intro.getRepo().getName()))
                .toList();
    }

    private void process(Target target) {
        Optional<Instant> previousFetchedAt = tx.execute(status ->
                history.previous(target.repoId(), target.runDate()).map(RepoDetailSnapshot::getFetchedAt));
        Optional<Texts> previousTexts = tx.execute(status ->
                history.previousWithReadme(target.repoId(), target.runDate())
                        .map(s -> new Texts(s.getReadme(), s.getChangelog())));

        Fetched fetched = fetch(target, Objects.requireNonNull(previousFetchedAt));
        tx.executeWithoutResult(status -> save(target, fetched, Objects.requireNonNull(previousTexts)));
    }

    private Fetched fetch(Target target, Optional<Instant> previousFetchedAt) {
        String owner = target.owner();
        String name = target.name();
        List<GitHubRelease> formal = List.of();
        try {
            List<GitHubRelease> all = formalReleases(gitHub.fetchReleases(owner, name));
            formal = all;
            List<GitHubRelease> toKeep = previousFetchedAt
                    .map(since -> all.stream().filter(r -> r.publishedAt().isAfter(since)).toList())
                    .orElseGet(() -> all.stream().limit(DetailHistory.FIRST_RELEASE_COUNT).toList());
            GitHubRepoInfo info = gitHub.fetchRepo(owner, name);
            Optional<String> readme = gitHub.fetchReadme(owner, name);
            Optional<String> changelog = gitHub.fetchChangelog(owner, name);
            if (readme.isEmpty()) {
                return Fetched.failed(README_MISSING, formal, info, changelog.orElse(null), clock.instant());
            }
            return new Fetched(null, formal, toKeep, info, readme.get(), changelog.orElse(null), clock.instant());
        } catch (GitHubClientException e) {
            log.warn("상세 수집 실패 {}/{}: {}", owner, name, e.getMessage());
            return Fetched.failed(e.getMessage(), formal, null, null, clock.instant());
        }
    }

    /** 정식 릴리스(draft·pre-release 제외, 발행일 있음)만 최신순으로. */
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

        RepoDetailSnapshot snapshot = new RepoDetailSnapshot(repo, run, DetailScope.FULL, fetched.failureReason() == null,
                fetched.fetchedAt());
        snapshot.setFailureReason(fetched.failureReason());
        snapshot.setLatestReleaseTag(fetched.formal().isEmpty() ? null : fetched.formal().getFirst().tag());
        snapshot.setReadme(fetched.readme());
        snapshot.setChangelog(fetched.changelog());
        if (snapshot.isSuccess() && fetched.readme() != null && previousTexts.isPresent()) {
            Texts before = previousTexts.get();
            snapshot.setReadmeDiff(TextChanges.readmeDiff(before.readme(), fetched.readme()));
            // 직전에 CHANGELOG가 없었으면 비교할 것이 없으므로 추가분도 없다 (새로 만든 파일 전체를 추가분으로 보지 않음)
            if (before.changelog() != null && fetched.changelog() != null) {
                snapshot.setChangelogAdded(TextChanges.changelogAdded(before.changelog(), fetched.changelog()));
            }
        }
        snapshots.save(snapshot);

        if (fetched.info() != null && fetched.info().createdAt() != null) {
            repo.setGithubCreatedAt(fetched.info().createdAt());
        }
        if (snapshot.isSuccess()) {
            for (GitHubRelease r : fetched.toKeep()) {
                upsert(repo, r, fetched.fetchedAt());
            }
        }

        if (!snapshot.isSuccess() && intro.getVolume() != IntroVolume.SHORT) {
            intro.setVolume(IntroVolume.SHORT);
            intro.setShortReason(ShortReason.DETAIL_FAILED);
            intro.setAnalysisStatus(AnalysisStatus.NOT_REQUIRED);
            intro.setUpdatedAt(clock.instant());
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

    private record Target(long runId, LocalDate runDate, long introId, long repoId, String owner, String name) {}

    private record Texts(String readme, String changelog) {}

    /**
     * GitHub에서 받은 것. 범위는 항상 {@link DetailScope#FULL}이다.
     *
     * @param failureReason 실패 사유, 성공이면 null
     * @param formal        정식 릴리스 전부 (최신순)
     * @param toKeep        저장할 릴리스: 새 릴리스, 기록이 없으면 최근 3개. 실패면 비어 있음
     */
    private record Fetched(String failureReason, List<GitHubRelease> formal, List<GitHubRelease> toKeep,
                           GitHubRepoInfo info, String readme, String changelog, Instant fetchedAt) {

        static Fetched failed(String reason, List<GitHubRelease> formal, GitHubRepoInfo info, String changelog,
                              Instant at) {
            return new Fetched(reason == null || reason.isBlank() ? "상세 수집 실패" : reason, formal, List.of(), info,
                    null, changelog, at);
        }
    }
}
