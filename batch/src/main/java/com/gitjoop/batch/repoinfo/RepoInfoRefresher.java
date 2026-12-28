package com.gitjoop.batch.repoinfo;

import com.gitjoop.batch.support.Pauser;
import com.gitjoop.core.config.CoreConfiguration;
import com.gitjoop.core.config.GitjoopProperties;
import com.gitjoop.core.intro.IntroductionRepository;
import com.gitjoop.core.log.LogSafe;
import com.gitjoop.core.port.AlertType;
import com.gitjoop.core.port.OperatorAlertPort;
import com.gitjoop.core.repo.Repo;
import com.gitjoop.core.repo.RepoDailyStat;
import com.gitjoop.core.repo.RepoDailyStatRepository;
import com.gitjoop.core.repo.RepoRepository;
import com.gitjoop.core.trending.TrendingEntryRepository;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CancellationException;
import java.util.concurrent.Executor;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.stream.Collectors;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

@Component
public class RepoInfoRefresher {

    private static final Logger log = LoggerFactory.getLogger(RepoInfoRefresher.class);

    static final Duration RETRY_DELAY = Duration.ofSeconds(30);
    static final int DAILY_STAT_LISTED_DAYS = 30;

    private final RepoInfoClient client;
    private final RepoImageFetcher images;
    private final RepoRepository repos;
    private final IntroductionRepository introductions;
    private final TrendingEntryRepository trendingEntries;
    private final RepoDailyStatRepository dailyStats;
    private final OperatorAlertPort alerts;
    private final TransactionTemplate tx;
    private final Clock clock;
    private final Pauser pauser;
    private final int batchSize;
    private final AtomicBoolean running = new AtomicBoolean();

    public RepoInfoRefresher(
            RepoInfoClient client,
            RepoImageFetcher images,
            RepoRepository repos,
            IntroductionRepository introductions,
            TrendingEntryRepository trendingEntries,
            RepoDailyStatRepository dailyStats,
            OperatorAlertPort alerts,
            PlatformTransactionManager transactionManager,
            Clock clock,
            ObjectProvider<Pauser> pauser,
            GitjoopProperties properties) {
        this.client = client;
        this.images = images;
        this.repos = repos;
        this.introductions = introductions;
        this.trendingEntries = trendingEntries;
        this.dailyStats = dailyStats;
        this.alerts = alerts;
        this.tx = new TransactionTemplate(transactionManager);
        this.clock = clock;
        this.pauser = pauser.getIfAvailable(Pauser::system);
        this.batchSize = properties.repoInfo().batchSize();
    }

    public Optional<Summary> refresh() {
        if (!running.compareAndSet(false, true)) {
            log.info("레포 정보 갱신이 이미 돌고 있어 건너뜁니다");
            return Optional.empty();
        }
        try {
            return Optional.of(runLocked(false));
        } finally {
            running.set(false);
        }
    }

    public Optional<Summary> refreshUnfetched() {
        if (!running.compareAndSet(false, true)) {
            log.info("레포 정보 갱신이 이미 돌고 있어 첫 정보 받기를 건너뜁니다");
            return Optional.empty();
        }
        try {
            return Optional.of(runLocked(true));
        } finally {
            running.set(false);
        }
    }

    public boolean startIn(Executor executor) {
        if (!running.compareAndSet(false, true)) {
            return false;
        }
        try {
            executor.execute(() -> {
                try {
                    runLocked(false);
                } catch (CancellationException e) {
                    log.info("레포 정보 갱신 중단(인터럽트)");
                } catch (RuntimeException e) {
                    log.error("레포 정보 갱신 실패", e);
                } finally {
                    running.set(false);
                }
            });
            return true;
        } catch (RuntimeException e) {
            running.set(false);
            throw e;
        }
    }

    public boolean isRunning() {
        return running.get();
    }

    private Summary runLocked(boolean onlyUnfetched) {
        LocalDate today = LocalDate.ofInstant(clock.instant(), CoreConfiguration.ZONE);
        List<Target> targets = Objects.requireNonNull(tx.execute(status -> introductions.findArchivedRepos().stream()
                .filter(r -> !onlyUnfetched || r.getInfoDate() == null)
                .map(Target::of)
                .toList()));
        Tally tally = new Tally();
        StatTally stats = new StatTally();
        for (Chunk chunk : chunks(targets)) {
            refreshChunk(chunk, today, tally, onlyUnfetched ? null : stats);
        }
        Summary summary = new Summary(targets.size(), tally.received, tally.missing, tally.failed);
        log.info(
                "레포 정보 갱신 끝: 대상 {}개, 받음 {}개, 응답 없음 {}개, 묶음 실패로 못 받음 {}개",
                summary.targets(),
                summary.received(),
                summary.missing(),
                summary.failed());
        if (!onlyUnfetched && summary.targets() > 0 && summary.received() == 0) {
            alert(today, summary, Objects.requireNonNullElse(tally.firstFailure, "알 수 없음"));
        }
        if (!onlyUnfetched) {
            int others = recordOthers(targets, today, stats);
            int statTargets = targets.size() + others;
            log.info(
                    "레포 하루 기록 끝: 대상 {}개, 저장 {}개, 못 받음 {}개",
                    statTargets,
                    stats.saved,
                    statTargets - stats.saved - stats.alreadySaved);
        }
        return summary;
    }

    private int recordOthers(List<Target> archived, LocalDate today, StatTally stats) {
        List<Target> others;
        try {
            others = findOthers(archived, today);
        } catch (RuntimeException e) {
            throwIfInterrupted(e);
            log.warn("레포 하루 기록의 그 밖의 대상을 읽지 못함 ({})", LogSafe.describe(e));
            return 0;
        }
        for (Chunk chunk : chunks(others)) {
            try {
                recordChunk(chunk, today, stats);
            } catch (CancellationException e) {
                throw e;
            } catch (RuntimeException e) {
                throwIfInterrupted(e);
                log.warn("레포 하루 기록 묶음 {}개를 처리하지 못함 ({})", chunk.targets().size(), LogSafe.describe(e));
            }
        }
        return others.size();
    }

    private List<Target> findOthers(List<Target> archived, LocalDate today) {
        Set<Long> archivedIds = archived.stream().map(Target::repoId).collect(Collectors.toSet());
        return trendingEntries.findReposListedSince(today.minusDays(DAILY_STAT_LISTED_DAYS)).stream()
                .map(Target::of)
                .filter(t -> !archivedIds.contains(t.repoId()))
                .toList();
    }

    private void recordChunk(Chunk chunk, LocalDate today, StatTally stats) {
        List<@Nullable FetchedRepoInfo> fetched = fetchChunk(chunk, new Tally());
        if (fetched == null) {
            return;
        }
        Instant fetchedAt = clock.instant();
        for (int i = 0; i < fetched.size(); i++) {
            FetchedRepoInfo info = fetched.get(i);
            if (info != null) {
                saveDailyStat(chunk.targets().get(i).repoId(), info, today, fetchedAt, stats);
            }
        }
    }

    private void saveDailyStat(long repoId, FetchedRepoInfo info, LocalDate today, Instant fetchedAt, StatTally stats) {
        throwIfInterrupted(null);
        try {
            StatResult result =
                    Objects.requireNonNull(tx.execute(status -> writeDailyStat(repoId, info, today, fetchedAt)));
            if (result == StatResult.SAVED) {
                stats.saved++;
            } else if (result == StatResult.ALREADY_SAVED) {
                stats.alreadySaved++;
            }
        } catch (RuntimeException e) {
            throwIfInterrupted(e);
            log.warn("레포 {}의 하루 기록을 저장하지 못함 ({})", repoId, LogSafe.describe(e));
        }
    }

    private StatResult writeDailyStat(long repoId, FetchedRepoInfo info, LocalDate today, Instant fetchedAt) {
        Repo repo = repos.findById(repoId).orElse(null);
        if (repo == null) {
            return StatResult.NO_VALUE;
        }
        updateNodeId(repo, info);
        if (dailyStats.existsByRepoIdAndStatDate(repoId, today)) {
            return StatResult.ALREADY_SAVED;
        }
        FetchedDailyStat stat = info.dailyStat();
        if (stat == null) {
            return StatResult.NO_VALUE;
        }
        dailyStats.save(new RepoDailyStat(
                repo,
                today,
                fetchedAt,
                info.info().stars(),
                stat.forks(),
                stat.openIssues(),
                stat.pushedAt(),
                info.info().topics()));
        return StatResult.SAVED;
    }

    private static void updateNodeId(Repo repo, FetchedRepoInfo info) {
        if (!info.nodeId().equals(repo.getGithubNodeId())) {
            repo.setGithubNodeId(info.nodeId());
        }
    }

    private List<Chunk> chunks(List<Target> targets) {
        List<Chunk> out = new ArrayList<>();
        for (boolean byId : new boolean[] {true, false}) {
            List<Target> group =
                    targets.stream().filter(t -> (t.nodeId() != null) == byId).toList();
            for (int i = 0; i < group.size(); i += batchSize) {
                out.add(new Chunk(group.subList(i, Math.min(i + batchSize, group.size())), byId));
            }
        }
        return out;
    }

    private @Nullable List<@Nullable FetchedRepoInfo> fetchChunk(Chunk chunk, Tally tally) {
        throwIfInterrupted(null);
        List<@Nullable FetchedRepoInfo> fetched = fetchWithRetry(chunk.targets(), chunk.byId(), tally);
        throwIfInterrupted(null);
        if (fetched != null && fetched.size() != chunk.targets().size()) {
            log.warn("레포 정보 묶음 {}개의 응답이 {}개라 쓰지 않음", chunk.targets().size(), fetched.size());
            tally.failure("묶음 응답 개수가 요청과 다름");
            return null;
        }
        return fetched;
    }

    private void refreshChunk(Chunk requested, LocalDate today, Tally tally, @Nullable StatTally stats) {
        List<Target> chunk = requested.targets();
        List<@Nullable FetchedRepoInfo> fetched = fetchChunk(requested, tally);
        if (fetched == null) {
            tally.failed += chunk.size();
            return;
        }
        Instant fetchedAt = clock.instant();
        List<Long> saved = new ArrayList<>();
        tx.executeWithoutResult(status -> {
            for (int i = 0; i < chunk.size(); i++) {
                Target target = chunk.get(i);
                FetchedRepoInfo info = fetched.get(i);
                Repo repo = repos.findById(target.repoId()).orElse(null);
                if (repo == null) {
                    continue;
                }
                if (info == null) {
                    repo.markInfoMissing();
                    tally.missing++;
                    tally.failure("응답에 저장소 없음(삭제·비공개·접근 불가) " + target.owner() + "/" + target.name());
                } else {
                    repo.updateInfo(info.info(), today);
                    updateNodeId(repo, info);
                    tally.received++;
                    saved.add(target.repoId());
                }
            }
        });
        for (int i = 0; i < chunk.size(); i++) {
            FetchedRepoInfo info = fetched.get(i);
            long repoId = chunk.get(i).repoId();
            if (info != null && saved.contains(repoId)) {
                if (stats != null) {
                    saveDailyStat(repoId, info, today, fetchedAt, stats);
                }
                throwIfInterrupted(null);
                images.sync(repoId, info);
            }
        }
    }

    private @Nullable List<@Nullable FetchedRepoInfo> fetchWithRetry(List<Target> chunk, boolean byId, Tally tally) {
        for (int attempt = 1; ; attempt++) {
            try {
                return fetch(chunk, byId);
            } catch (RepoInfoClientException e) {
                throwIfInterrupted(e);
                tally.failure("묶음 요청 실패 (" + LogSafe.describe(e) + ")");
                if (attempt >= 2) {
                    log.warn("레포 정보 묶음 {}개를 다시 보내도 받지 못함: {}", chunk.size(), LogSafe.describe(e));
                    return null;
                }
                log.warn("레포 정보 묶음 {}개 요청 실패, {} 뒤 다시 보냄: {}", chunk.size(), RETRY_DELAY, LogSafe.describe(e));
                try {
                    pauser.pause(RETRY_DELAY);
                } catch (InterruptedException ie) {
                    Thread.currentThread().interrupt();
                    throw cancelled(ie);
                }
            }
        }
    }

    private List<@Nullable FetchedRepoInfo> fetch(List<Target> chunk, boolean byId) {
        if (byId) {
            return client.fetchByIds(
                    chunk.stream().map(t -> Objects.requireNonNull(t.nodeId())).toList());
        }
        return client.fetchByNames(
                chunk.stream().map(t -> new RepoName(t.owner(), t.name())).toList());
    }

    private static void throwIfInterrupted(@Nullable Throwable cause) {
        if (Thread.currentThread().isInterrupted()) {
            throw cancelled(cause);
        }
    }

    private static CancellationException cancelled(@Nullable Throwable cause) {
        CancellationException e = new CancellationException("레포 정보 갱신이 인터럽트되어 중단됨");
        if (cause != null) {
            e.initCause(cause);
        }
        return e;
    }

    private void alert(LocalDate today, Summary summary, String firstFailure) {
        try {
            alerts.sendAlert(
                    AlertType.REPO_INFO_FAILED,
                    today,
                    "저장소 정보를 하나도 받지 못했습니다. 대상 " + summary.targets() + "개. 첫 실패 이유: " + firstFailure);
        } catch (RuntimeException e) {
            log.error("운영자 알림 {}을 보내지 못함 ({}). 다시 보내지 않는다", AlertType.REPO_INFO_FAILED, today, e);
        }
    }

    public record Summary(int targets, int received, int missing, int failed) {}

    private record Target(long repoId, @Nullable String nodeId, String owner, String name) {

        static Target of(Repo repo) {
            return new Target(
                    Objects.requireNonNull(repo.getId()), repo.getGithubNodeId(), repo.getOwner(), repo.getName());
        }
    }

    private record Chunk(List<Target> targets, boolean byId) {}

    private enum StatResult {
        SAVED,
        ALREADY_SAVED,
        NO_VALUE
    }

    private static final class StatTally {
        int saved;
        int alreadySaved;
    }

    private static final class Tally {
        int received;
        int missing;
        int failed;

        @Nullable String firstFailure;

        void failure(String reason) {
            if (firstFailure == null) {
                firstFailure = reason;
            }
        }
    }
}
