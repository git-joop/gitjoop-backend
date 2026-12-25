package com.gitjoop.batch.describe;

import com.gitjoop.batch.llm.LlmClient;
import com.gitjoop.batch.repoinfo.RepoInfoRefresher;
import com.gitjoop.core.config.CoreConfiguration;
import com.gitjoop.core.config.GitjoopProperties;
import com.gitjoop.core.describe.DescriptionCallKind;
import com.gitjoop.core.describe.RepoDescriptionCallRepository;
import com.gitjoop.core.describe.RepoDescriptionRepository;
import com.gitjoop.core.describe.RepoDescriptionRepository.RetryTarget;
import com.gitjoop.core.port.RepoDescriptionRegenerateResult;
import com.gitjoop.core.repo.RepoDetailSnapshotRepository;
import com.gitjoop.core.repo.RepoRepository;
import com.gitjoop.core.run.DailyRunRepository;
import java.time.Clock;
import java.time.LocalDate;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CancellationException;
import java.util.concurrent.Executor;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.LongConsumer;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

@Component
public class DescribeJob {

    private static final Logger log = LoggerFactory.getLogger(DescribeJob.class);

    private final RepoInfoRefresher repoInfo;
    private final GitjoopProperties properties;
    private final Clock clock;
    private final DescribeLookup lookup;
    private final DescribeCallLog callLog;
    private final RepoDescriber describer;
    private final ReadmeCheck readmeCheck;
    private final AtomicBoolean running = new AtomicBoolean();
    private volatile boolean stopping;

    public DescribeJob(
            LlmClient llm,
            RepoInfoRefresher repoInfo,
            RepoRepository repos,
            DailyRunRepository runs,
            RepoDetailSnapshotRepository snapshots,
            RepoDescriptionRepository descriptions,
            RepoDescriptionCallRepository calls,
            GitjoopProperties properties,
            PlatformTransactionManager transactionManager,
            Clock clock) {
        TransactionTemplate tx = new TransactionTemplate(transactionManager);
        this.repoInfo = repoInfo;
        this.properties = properties;
        this.clock = clock;
        this.lookup = new DescribeLookup(repos, runs, snapshots, descriptions, calls, tx);
        this.callLog = new DescribeCallLog(descriptions, calls, properties, tx, clock);
        this.describer = new RepoDescriber(
                llm, new DescribePrompt(properties.llm().maxInputChars()), properties, lookup, callLog);
        this.readmeCheck = new ReadmeCheck(lookup, describer, properties);
    }

    public record Summary(int created, int rewritten, int judged, int failed, int skippedCost) {}

    public boolean enabled() {
        return properties.describe().since() != null;
    }

    public Optional<Summary> run() {
        if (!enabled()) {
            log.info("gitjoop.describe.since가 비어 레포 설명 작업을 하지 않습니다");
            return Optional.empty();
        }
        if (!running.compareAndSet(false, true)) {
            log.info("레포 설명 작업이 이미 돌고 있어 건너뜁니다");
            return Optional.empty();
        }
        try {
            return Optional.of(runLocked());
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
                    runLocked();
                } catch (CancellationException e) {
                    log.info("레포 설명 작업 중단(인터럽트)");
                } catch (RuntimeException e) {
                    log.error("레포 설명 작업 실패", e);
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

    public void stopStartingRepos() {
        stopping = true;
    }

    public boolean isRunning() {
        return running.get();
    }

    public RepoDescriptionRegenerateResult regenerate(String fullName) {
        if (!enabled()) {
            return RepoDescriptionRegenerateResult.DISABLED;
        }
        if (!running.compareAndSet(false, true)) {
            return RepoDescriptionRegenerateResult.ALREADY_RUNNING;
        }
        try {
            LocalDate today = today();
            Optional<Long> repoId = lookup.repoId(fullName);
            if (repoId.isEmpty()) {
                return RepoDescriptionRegenerateResult.NOT_FOUND;
            }
            DescribeDay day = callLog.startDay(today);
            if (day.overLimit()) {
                return RepoDescriptionRegenerateResult.COST_LIMIT;
            }
            Optional<DescribeSource> source = lookup.latestSource(repoId.get(), today);
            if (source.isEmpty()) {
                return RepoDescriptionRegenerateResult.NO_DETAIL;
            }
            RepoDescriber.Outcome outcome =
                    describer.describe(day, repoId.get(), source.get(), DescriptionCallKind.ADMIN, null);
            return switch (outcome) {
                case DONE -> RepoDescriptionRegenerateResult.DONE;
                case FAILED -> RepoDescriptionRegenerateResult.AI_FAILED;
                case COST_LIMIT -> RepoDescriptionRegenerateResult.COST_LIMIT;
            };
        } finally {
            running.set(false);
        }
    }

    private LocalDate today() {
        return LocalDate.ofInstant(clock.instant(), CoreConfiguration.ZONE);
    }

    private Summary runLocked() {
        LocalDate since = properties.describe().since();
        if (since == null) {
            return new Summary(0, 0, 0, 0, 0);
        }
        LocalDate today = today();
        try {
            repoInfo.refreshUnfetched();
        } catch (CancellationException e) {
            throw e;
        } catch (RuntimeException e) {
            log.warn("새 아카이브 레포의 첫 정보 받기 실패", e);
        }
        DescribeDay day = callLog.startDay(today);
        Set<Long> handled = new HashSet<>();
        eachRepo(
                day,
                handled,
                lookup.toCreate(since),
                repoId -> lookup.latestSource(repoId, today)
                        .ifPresentOrElse(
                                source -> describer.describe(day, repoId, source, DescriptionCallKind.NEW, null),
                                () -> log.info("레포 {}는 README가 있는 성공한 상세 수집이 없어 레포 설명을 건너뜁니다", repoId)));
        eachRepo(
                day,
                handled,
                lookup.toJudge(today),
                repoId ->
                        lookup.todaySource(repoId, today).ifPresent(source -> readmeCheck.check(day, repoId, source)));
        List<RetryTarget> retries = lookup.toRetry(today);
        Set<Long> unseen = retries.stream()
                .filter(RetryTarget::getUnseen)
                .map(RetryTarget::getRepoId)
                .collect(Collectors.toSet());
        eachRepo(day, handled, retries.stream().map(RetryTarget::getRepoId).toList(), repoId -> {
            if (unseen.contains(repoId)) {
                readmeCheck.checkLatest(day, repoId);
            } else {
                readmeCheck.retry(day, repoId);
            }
        });
        if (stopping) {
            log.info("앱이 닫히는 중이라 레포 설명 작업이 새 레포를 시작하지 않고 끝납니다");
        }
        Summary summary = day.summary();
        log.info(
                "레포 설명 작업 끝: 새로 씀 {}개, 고쳐 씀 {}개, 판단 {}번, 실패 {}번, 한도로 미룸 {}번",
                summary.created(),
                summary.rewritten(),
                summary.judged(),
                summary.failed(),
                summary.skippedCost());
        return summary;
    }

    private void eachRepo(DescribeDay day, Set<Long> handled, List<Long> repoIds, LongConsumer work) {
        for (long repoId : repoIds) {
            DescribeInterrupt.check(null);
            if (stopping) {
                return;
            }
            if (handled.add(repoId)) {
                isolated(day, repoId, work);
            }
        }
    }

    private void isolated(DescribeDay day, long repoId, LongConsumer work) {
        try {
            if (!lookup.calledOn(repoId, day.today())) {
                work.accept(repoId);
            }
        } catch (CallNotRecordedException e) {
            throw e;
        } catch (RuntimeException e) {
            DescribeInterrupt.check(e);
            log.error("레포 {}의 레포 설명을 만들지 못해 다음 레포로 넘어갑니다", repoId, e);
            day.countFailed();
        }
    }
}
