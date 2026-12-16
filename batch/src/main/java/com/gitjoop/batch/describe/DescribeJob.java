package com.gitjoop.batch.describe;

import com.gitjoop.batch.llm.LlmClient;
import com.gitjoop.batch.repoinfo.RepoInfoRefresher;
import com.gitjoop.core.config.CoreConfiguration;
import com.gitjoop.core.config.GitjoopProperties;
import com.gitjoop.core.describe.DescriptionCallKind;
import com.gitjoop.core.describe.RepoDescriptionCallRepository;
import com.gitjoop.core.describe.RepoDescriptionRepository;
import com.gitjoop.core.port.RepoDescriptionRegenerateResult;
import com.gitjoop.core.repo.RepoDetailSnapshotRepository;
import com.gitjoop.core.repo.RepoRepository;
import com.gitjoop.core.run.DailyRunRepository;
import java.time.Clock;
import java.time.LocalDate;
import java.util.HashSet;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CancellationException;
import java.util.concurrent.Executor;
import java.util.concurrent.atomic.AtomicBoolean;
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
        for (long repoId : lookup.toCreate(since)) {
            if (take(handled, repoId, today)) {
                lookup.latestSource(repoId, today)
                        .ifPresentOrElse(
                                source -> describer.describe(day, repoId, source, DescriptionCallKind.NEW, null),
                                () -> log.info("레포 {}는 README가 있는 성공한 상세 수집이 없어 레포 설명을 건너뜁니다", repoId));
            }
        }
        for (long repoId : lookup.toJudge(today)) {
            if (take(handled, repoId, today)) {
                lookup.todaySource(repoId, today).ifPresent(source -> readmeCheck.check(day, repoId, source));
            }
        }
        for (long repoId : lookup.toRetry(today)) {
            if (take(handled, repoId, today)) {
                readmeCheck.retry(day, repoId);
            }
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

    private boolean take(Set<Long> handled, long repoId, LocalDate today) {
        if (Thread.currentThread().isInterrupted()) {
            throw new CancellationException("레포 설명 작업이 인터럽트되어 중단됨");
        }
        if (!handled.add(repoId)) {
            return false;
        }
        return !lookup.calledOn(repoId, today);
    }
}
