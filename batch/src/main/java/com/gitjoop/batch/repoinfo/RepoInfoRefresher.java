package com.gitjoop.batch.repoinfo;

import com.gitjoop.batch.send.Pauser;
import com.gitjoop.core.config.CoreConfiguration;
import com.gitjoop.core.log.LogSafe;
import com.gitjoop.core.port.AlertType;
import com.gitjoop.core.port.OperatorAlertPort;
import com.gitjoop.core.repo.Repo;
import com.gitjoop.core.repo.RepoRepository;
import java.time.Clock;
import java.time.Duration;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.CancellationException;
import java.util.concurrent.Executor;
import java.util.concurrent.atomic.AtomicBoolean;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

@Component
public class RepoInfoRefresher {

    private static final Logger log = LoggerFactory.getLogger(RepoInfoRefresher.class);

    public static final int DEFAULT_BATCH_SIZE = 50;
    static final Duration RETRY_DELAY = Duration.ofSeconds(30);

    private final RepoInfoClient client;
    private final RepoImageFetcher images;
    private final RepoRepository repos;
    private final OperatorAlertPort alerts;
    private final TransactionTemplate tx;
    private final Clock clock;
    private final Pauser pauser;
    private final int batchSize;
    private final AtomicBoolean running = new AtomicBoolean();

    @Autowired
    public RepoInfoRefresher(
            RepoInfoClient client,
            RepoImageFetcher images,
            RepoRepository repos,
            OperatorAlertPort alerts,
            PlatformTransactionManager transactionManager,
            Clock clock,
            ObjectProvider<Pauser> pauser,
            @Value("${gitjoop.repo-info.batch-size:" + DEFAULT_BATCH_SIZE + "}") int batchSize) {
        this(
                client,
                images,
                repos,
                alerts,
                transactionManager,
                clock,
                pauser.getIfAvailable(Pauser::system),
                batchSize);
    }

    public RepoInfoRefresher(
            RepoInfoClient client,
            RepoImageFetcher images,
            RepoRepository repos,
            OperatorAlertPort alerts,
            PlatformTransactionManager transactionManager,
            Clock clock,
            Pauser pauser,
            int batchSize) {
        if (batchSize < 1) {
            throw new IllegalArgumentException("gitjoop.repo-info.batch-size는 1 이상이어야 합니다: " + batchSize);
        }
        this.client = client;
        this.images = images;
        this.repos = repos;
        this.alerts = alerts;
        this.tx = new TransactionTemplate(transactionManager);
        this.clock = clock;
        this.pauser = pauser;
        this.batchSize = batchSize;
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
        List<Target> targets = Objects.requireNonNull(tx.execute(status -> repos.findArchived().stream()
                .filter(r -> !onlyUnfetched || r.getInfoDate() == null)
                .map(r -> new Target(Objects.requireNonNull(r.getId()), r.getGithubNodeId(), r.getOwner(), r.getName()))
                .toList()));
        List<Target> withId = targets.stream().filter(t -> t.nodeId() != null).toList();
        List<Target> withoutId =
                targets.stream().filter(t -> t.nodeId() == null).toList();
        Tally tally = new Tally();
        for (List<Target> chunk : chunks(withId)) {
            refreshChunk(chunk, true, today, tally);
        }
        for (List<Target> chunk : chunks(withoutId)) {
            refreshChunk(chunk, false, today, tally);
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
        return summary;
    }

    private List<List<Target>> chunks(List<Target> targets) {
        List<List<Target>> out = new ArrayList<>();
        for (int i = 0; i < targets.size(); i += batchSize) {
            out.add(targets.subList(i, Math.min(i + batchSize, targets.size())));
        }
        return out;
    }

    private void refreshChunk(List<Target> chunk, boolean byId, LocalDate today, Tally tally) {
        if (Thread.currentThread().isInterrupted()) {
            throw cancelled(null);
        }
        List<@Nullable FetchedRepoInfo> fetched = fetchWithRetry(chunk, byId, tally);
        if (Thread.currentThread().isInterrupted()) {
            throw cancelled(null);
        }
        if (fetched == null) {
            tally.failed += chunk.size();
            return;
        }
        if (fetched.size() != chunk.size()) {
            tally.failed += chunk.size();
            tally.failure("묶음 응답 개수가 요청과 다름");
            return;
        }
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
                    tally.failure("응답에 레포 없음(삭제·비공개·접근 불가) " + target.owner() + "/" + target.name());
                } else {
                    repo.updateInfo(info.info(), today);
                    if (!info.nodeId().equals(repo.getGithubNodeId())) {
                        repo.setGithubNodeId(info.nodeId());
                    }
                    tally.received++;
                    saved.add(target.repoId());
                }
            }
        });
        for (int i = 0; i < chunk.size(); i++) {
            FetchedRepoInfo info = fetched.get(i);
            long repoId = chunk.get(i).repoId();
            if (info != null && saved.contains(repoId)) {
                if (Thread.currentThread().isInterrupted()) {
                    throw cancelled(null);
                }
                images.sync(repoId, info);
            }
        }
    }

    private @Nullable List<@Nullable FetchedRepoInfo> fetchWithRetry(List<Target> chunk, boolean byId, Tally tally) {
        for (int attempt = 1; ; attempt++) {
            try {
                return fetch(chunk, byId);
            } catch (RepoInfoClientException e) {
                if (Thread.currentThread().isInterrupted()) {
                    throw cancelled(e);
                }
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
                    "레포 정보를 하나도 받지 못했습니다. 대상 " + summary.targets() + "개. 첫 실패 이유: " + firstFailure);
        } catch (RuntimeException e) {
            log.error("운영자 알림 {}을 보내지 못함 ({}). 다시 보내지 않는다", AlertType.REPO_INFO_FAILED, today, e);
        }
    }

    public record Summary(int targets, int received, int missing, int failed) {}

    private record Target(long repoId, @Nullable String nodeId, String owner, String name) {}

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
