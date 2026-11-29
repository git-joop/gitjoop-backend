package com.gitjoop.batch.analyze;

import com.gitjoop.batch.detail.DetailHistory;
import com.gitjoop.core.config.CoreConfiguration;
import com.gitjoop.core.config.GitjoopProperties;
import com.gitjoop.core.intro.AnalysisStatus;
import com.gitjoop.core.intro.Introduction;
import com.gitjoop.core.intro.IntroVolume;
import com.gitjoop.core.intro.ShortReason;
import com.gitjoop.core.port.OperatorAlertPort;
import com.gitjoop.core.repo.Repo;
import com.gitjoop.core.repo.RepoDetailSnapshot;
import com.gitjoop.core.run.DailyRun;
import com.gitjoop.core.trending.TrendingEntry;
import com.gitjoop.core.view.AlertType;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.Instant;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.time.Duration;
import java.util.Queue;
import java.util.concurrent.CancellationException;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * 4단계 AI 분석 (02-architecture.md §2.3, F-023, F-024, F-025, F-032, DEC-14).
 *
 * <ul>
 *   <li><b>대상</b>: 그날 소개 행 중 {@code analysis_status = PENDING}인 행만. 순위·이력으로 대상을 다시 고르지 않는다(§2.6).
 *       실패·마감·한도로 짧은 소개가 된 행은 PENDING이 아니므로 재실행 때 다시 부르지 않는다(§2.4).
 *   <li><b>호출</b>: 가상 스레드 작업자들이 대기 행을 순위순으로 꺼내 동시에 부른다. 동시 호출 수는 {@code gitjoop.analyze.concurrency}(기본 {@value #DEFAULT_CONCURRENCY}).
 *       전체 소개 프롬프트·스키마 하나({@link AnalysisPrompt}). 다시 요청하지 않는다.
 *   <li><b>실패</b>(호출 오류, JSON으로 읽을 수 없음, {@code refusal}·{@code max_tokens}): 짧은 소개 + {@link ShortReason#AI_FAILED}.
 *       응답이 왔으면 토큰·비용은 저장한다(누적 비용에 들어감).
 *   <li><b>근거</b>(DEC-13): {@code evidenceIds}는 그 레포 입력에서 허용한 값만 남기고, 걸러서 하나도 남지 않으면
 *       {@code reason}도 {@code null}로 저장한다.
 *   <li><b>비용 한도</b>(F-032): 호출 직전에 그날 누적 비용(저장된 {@code cost_usd} 합 + 이번 실행에서 받은 비용)이
 *       한도를 넘었으면 부르지 않고 짧은 소개 + {@link ShortReason#COST_LIMIT}. 운영자 알림 {@code AI_COST_LIMIT}은
 *       누적이 한도를 넘으면(남은 레포가 없어도) 보낸다. 호출 직전과 단계 끝에서 확인하고,
 *       {@code daily_run.ai_cost_limit_alerted_at}으로 그날 1통만 보낸다(먼저 기록·커밋한 뒤 보냄, 실패해도 다시 보내지 않음).
 *   <li><b>07:50 마감</b>(F-025): 시각은 주입된 {@link Clock}에서만 읽는다. 마감 이후에 불리면 AI를 부르지 않고 대기 행을 모두
 *       짧은 소개 + {@link ShortReason#DEADLINE_PASSED}로 바꾼다. 실행 중 마감이 지나면 남은 작업을 취소(인터럽트)하고,
 *       마감 뒤에 도착한 응답도 버린다. 끝나지 않은 행은 모두 짧은 소개가 된다. 정리한 뒤에 늦게 온 응답도 토큰·비용은
 *       그 행에 남긴다(누적 비용에 들어감). {@code gitjoop.analyze.deadline-enabled=false}(기본 {@code true})이면 마감을 보지
 *       않는다(감시를 돌리지 않고 {@code DEADLINE_PASSED}도 만들지 않음, local 관리 명령용).
 *   <li><b>중단</b>: 이 단계를 부른 스레드가 인터럽트되면(앱 종료 등) 진행 중인 호출을 취소하고, 남은 행은
 *       {@code PENDING}으로 둔 채 {@link CancellationException}을 던진다(인터럽트 표시는 되살림). 재시작해 이 단계를 다시
 *       부르면 남은 행부터 이어서 한다(§2.3). 이미 도착한 응답은 평소처럼 저장한다.
 * </ul>
 * {@code daily_run.status}는 바꾸지 않는다(스케줄러 BE-012). 이 단계는 LlmClient를 감싸지 않고 규칙을 직접 지킨다(§3).
 * {@code change_summary}·{@code IntroVolume.CHANGE}·유형 칸은 쓰지 않는다.
 */
@Component
public class LlmAnalyzeStep implements AnalyzeStep {

    private static final Logger log = LoggerFactory.getLogger(LlmAnalyzeStep.class);

    static final int DEFAULT_CONCURRENCY = 4;
    /** 마감 확인 간격. 응답이 모두 오면 바로 깨어난다. */
    static final long POLL_MILLIS = 50;
    /** 취소 뒤 작업이 정리되기를 기다리는 최대 시간. 테스트만 바꾼다. */
    Duration cancelGrace = Duration.ofSeconds(10);
    private static final BigDecimal MILLION = BigDecimal.valueOf(1_000_000);

    private final LlmClient llm;
    private final DetailHistory history;
    private final OperatorAlertPort alerts;
    private final GitjoopProperties properties;
    private final EntityManager em;
    private final TransactionTemplate tx;
    private final Clock clock;
    private final AnalysisPrompt prompt;
    private final int concurrency;
    private final boolean deadlineEnabled;

    public LlmAnalyzeStep(LlmClient llm, DetailHistory history, OperatorAlertPort alerts, GitjoopProperties properties,
                          EntityManager em, PlatformTransactionManager transactionManager, Clock clock,
                          @Value("${gitjoop.analyze.concurrency:" + DEFAULT_CONCURRENCY + "}") int concurrency,
                          @Value("${gitjoop.analyze.deadline-enabled:true}") boolean deadlineEnabled) {
        this.llm = llm;
        this.history = history;
        this.alerts = alerts;
        this.properties = properties;
        this.em = em;
        this.tx = new TransactionTemplate(transactionManager);
        this.clock = clock;
        this.prompt = new AnalysisPrompt(properties.llm().maxInputChars());
        this.concurrency = Math.max(1, concurrency);
        this.deadlineEnabled = deadlineEnabled;
    }

    @Override
    public void run(long runId) {
        DailyRun loaded = Objects.requireNonNull(tx.execute(status -> loadRun(runId)));
        Instant deadline = deadlineEnabled ? deadline(loaded) : null; // null: 마감을 보지 않음
        if (passed(deadline)) {
            int n = sweepPending(runId, AnalysisStatus.DEADLINE_PASSED, ShortReason.DEADLINE_PASSED);
            log.info("07:50 마감 이후라 AI를 부르지 않고 {}개를 짧은 소개로 바꿨습니다 (run {})", n, runId);
            alertIfOverLimit(runId, spentInDb(runId));
            return;
        }
        List<Job> jobs = Objects.requireNonNull(tx.execute(status -> jobs(loadRun(runId))));
        if (jobs.isEmpty()) {
            alertIfOverLimit(runId, spentInDb(runId));
            return;
        }
        BigDecimal spentBefore = spentInDb(runId);
        Execution execution = new Execution(runId, deadline, spentBefore, jobs);
        execution.run();
        // 단계 끝: 마지막 레포로 한도를 넘어 남은 레포가 없어도 알린다 (F-032)
        alertIfOverLimit(runId, execution.spent());
    }

    private BigDecimal spentInDb(long runId) {
        return Objects.requireNonNull(tx.execute(status -> spent(runId)));
    }

    // ── 실행 1번 ───────────────────────────────────────────

    /** 한 번의 실행 상태. 비용 확인·저장은 {@code this}로 잠가 한 번에 하나씩 한다. */
    private final class Execution {
        private final long runId;
        private final Instant deadline;
        private final List<Job> jobs;
        private BigDecimal spent;
        /** 부른 스레드가 인터럽트됨: 남은 행은 PENDING으로 둔다. */
        private volatile boolean aborted;
        /** 07:50 마감으로 취소함. */
        private volatile boolean cancelled;

        Execution(long runId, Instant deadline, BigDecimal spent, List<Job> jobs) {
            this.runId = runId;
            this.deadline = deadline;
            this.spent = spent;
            this.jobs = jobs;
        }

        void run() {
            Queue<Job> queue = new ConcurrentLinkedQueue<>(jobs); // 순위순으로 꺼낸다
            int workers = Math.min(concurrency, jobs.size());
            CountDownLatch done = new CountDownLatch(workers);
            ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor();
            try {
                for (int i = 0; i < workers; i++) {
                    executor.submit(() -> {
                        try {
                            Job job;
                            while (!stopping() && (job = queue.poll()) != null) {
                                analyzeSafely(job);
                            }
                        } finally {
                            done.countDown();
                        }
                    });
                }
                while (!awaitDone(done)) {
                    if (passed(deadline)) {
                        cancelled = true;
                        break;
                    }
                }
                if (aborted) {
                    log.warn("AI 분석 단계가 인터럽트되어 진행 중인 호출을 취소합니다. 남은 행은 대기로 둡니다 (run {})", runId);
                    executor.shutdownNow();
                } else if (cancelled) {
                    log.warn("07:50 마감이 지나 남은 AI 분석을 취소합니다 (run {})", runId);
                    executor.shutdownNow();
                }
            } finally {
                executor.shutdown();
                awaitTermination(executor);
            }
            if (aborted) {
                Thread.currentThread().interrupt();
                throw new CancellationException("AI 분석 단계가 중단되었습니다. 남은 대기 행은 그대로 둡니다 (run " + runId + ")");
            }
            // 취소되었거나 처리 중 오류로 남은 대기 행
            if (passed(deadline)) {
                sweepPending(runId, AnalysisStatus.DEADLINE_PASSED, ShortReason.DEADLINE_PASSED);
            } else {
                sweepPending(runId, AnalysisStatus.FAILED, ShortReason.AI_FAILED);
            }
        }

        private boolean stopping() {
            return aborted || cancelled || Thread.currentThread().isInterrupted();
        }

        /** 작업자가 모두 끝났으면 true. 부른 스레드가 인터럽트되면 중단으로 표시하고 true. 마감을 보지 않으면 끝까지 기다린다. */
        private boolean awaitDone(CountDownLatch done) {
            try {
                if (deadline == null) {
                    done.await();
                    return true;
                }
                return done.await(POLL_MILLIS, TimeUnit.MILLISECONDS);
            } catch (InterruptedException e) {
                aborted = true;
                return true;
            }
        }

        /** 작업자가 정리되기를 기다린다. 기다리는 중에 인터럽트되면 중단으로 표시하고 남은 작업을 취소한다. */
        private void awaitTermination(ExecutorService executor) {
            try {
                if (!executor.awaitTermination(cancelGrace.toMillis(), TimeUnit.MILLISECONDS)) {
                    log.warn("취소한 AI 분석 작업이 {} 안에 끝나지 않았습니다 (run {})", cancelGrace, runId);
                }
            } catch (InterruptedException e) {
                aborted = true;
                executor.shutdownNow();
            }
        }

        private void analyzeSafely(Job job) {
            try {
                Gate gate = beforeCall(job);
                if (gate == Gate.COST_LIMIT) {
                    // 모니터 밖에서 보낸다 (메일이 느려도 다른 작업자의 저장을 막지 않게)
                    alertIfOverLimit(runId, spent());
                }
                if (gate != Gate.CALL) {
                    return;
                }
                LlmResponse response;
                try {
                    response = llm.complete(job.request());
                } catch (RuntimeException e) {
                    afterFailure(job, e);
                    return;
                }
                afterResponse(job, response);
            } catch (RuntimeException e) {
                log.warn("AI 분석 처리 중 오류 {}: {}", job.fullName(), e.toString());
            }
        }

        /** 호출해도 되면 CALL. 마감·비용 한도면 짧은 소개로 저장한다. 중단이면 행을 그대로 둔다. */
        private synchronized Gate beforeCall(Job job) {
            if (aborted) {
                return Gate.SKIP;
            }
            if (passed(deadline) || (deadline != null && Thread.currentThread().isInterrupted())) {
                toShort(job, AnalysisStatus.DEADLINE_PASSED, ShortReason.DEADLINE_PASSED, null);
                return Gate.SKIP;
            }
            if (Thread.currentThread().isInterrupted()) {
                return Gate.SKIP; // 마감을 보지 않을 때의 취소: 행은 그대로 둔다
            }
            if (spent.compareTo(properties.llm().dailyCostLimitUsd()) > 0) {
                toShort(job, AnalysisStatus.COST_LIMIT, ShortReason.COST_LIMIT, null);
                return Gate.COST_LIMIT;
            }
            return Gate.CALL;
        }

        synchronized BigDecimal spent() {
            return spent;
        }

        private synchronized void afterFailure(Job job, RuntimeException e) {
            Thread.interrupted(); // 취소 인터럽트가 DB 저장을 방해하지 않게
            if (aborted) {
                log.info("AI 분석 중단으로 호출이 취소되어 대기로 둡니다: {}", job.fullName());
                return;
            }
            if (passed(deadline)) {
                toShort(job, AnalysisStatus.DEADLINE_PASSED, ShortReason.DEADLINE_PASSED, null);
                return;
            }
            log.warn("AI 호출 실패 {}: {}", job.fullName(), e.getMessage());
            toShort(job, AnalysisStatus.FAILED, ShortReason.AI_FAILED, null);
        }

        private synchronized void afterResponse(Job job, LlmResponse response) {
            Thread.interrupted();
            Usage usage = usage(response);
            spent = spent.add(usage.cost());
            if (passed(deadline)) {
                toShort(job, AnalysisStatus.DEADLINE_PASSED, ShortReason.DEADLINE_PASSED, usage);
                return;
            }
            if (response.stopReason() == LlmResponse.StopReason.REFUSAL
                    || response.stopReason() == LlmResponse.StopReason.MAX_TOKENS) {
                log.warn("AI 응답이 {}로 끝나 짧은 소개로 저장합니다: {}", response.stopReason(), job.fullName());
                toShort(job, AnalysisStatus.FAILED, ShortReason.AI_FAILED, usage);
                return;
            }
            Optional<AnalysisOutput> output = AnalysisOutput.parse(response.text());
            if (output.isEmpty()) {
                log.warn("AI 응답을 정해진 JSON으로 읽을 수 없어 짧은 소개로 저장합니다: {}", job.fullName());
                toShort(job, AnalysisStatus.FAILED, ShortReason.AI_FAILED, usage);
                return;
            }
            saveFull(job, output.get(), usage);
        }
    }

    // ── 비용 한도 알림 ─────────────────────────────────────

    /**
     * 누적 비용이 한도를 넘었고 그날 아직 보내지 않았으면 운영자 알림을 1통 보낸다 (F-032).
     * {@code ai_cost_limit_alerted_at}을 먼저 기록·커밋한 뒤 보내고, 보내기에 실패해도 다시 보내지 않는다.
     */
    private void alertIfOverLimit(long runId, BigDecimal spentNow) {
        BigDecimal limit = properties.llm().dailyCostLimitUsd();
        if (spentNow.compareTo(limit) <= 0) {
            return;
        }
        DailyRun run = tx.execute(status -> {
            DailyRun locked = em.find(DailyRun.class, runId, LockModeType.PESSIMISTIC_WRITE);
            if (locked.getAiCostLimitAlertedAt() != null) {
                return null;
            }
            locked.setAiCostLimitAlertedAt(clock.instant());
            locked.setUpdatedAt(clock.instant());
            return locked;
        });
        if (run == null) {
            return;
        }
        String message = "오늘 누적 AI 비용이 $" + spentNow.setScale(4, RoundingMode.HALF_UP).toPlainString()
                + "로 하루 한도 $" + limit.toPlainString()
                + "를 넘었어요. 이후 레포는 AI를 부르지 않고 짧은 소개로 저장해요.";
        try {
            alerts.sendAlert(AlertType.AI_COST_LIMIT, run.getRunDate(), message);
        } catch (RuntimeException e) {
            log.warn("AI 비용 한도 운영자 알림 실패 (run {}): {}", runId, e.toString());
        }
    }

    // ── 저장 ───────────────────────────────────────────────

    private void saveFull(Job job, AnalysisOutput output, Usage usage) {
        List<String> evidence = output.evidenceIdsWithin(job.allowedEvidenceIds());
        tx.executeWithoutResult(status -> {
            Introduction intro = pendingIntro(job.introId(), usage);
            if (intro == null) {
                return;
            }
            intro.setHook(output.hook());
            intro.setOneLiner(output.oneLiner());
            intro.setEasyExplanation(output.easyExplanation());
            intro.setReason(evidence.isEmpty() ? null : output.reason()); // 근거가 없으면 이유도 없음 (DEC-13)
            intro.setEvidenceIds(AnalysisOutput.toJsonArray(evidence));
            intro.setDetail(output.detail());
            intro.setAnalysisStatus(AnalysisStatus.DONE);
            applyUsage(intro, usage);
            intro.setAnalyzedAt(clock.instant());
            intro.setUpdatedAt(clock.instant());
        });
    }

    private void toShort(Job job, AnalysisStatus status, ShortReason reason, Usage usage) {
        tx.executeWithoutResult(s -> {
            Introduction intro = pendingIntro(job.introId(), usage);
            if (intro == null) {
                return;
            }
            markShort(intro, status, reason);
            if (usage != null) {
                applyUsage(intro, usage);
                intro.setAnalyzedAt(clock.instant());
            }
        });
    }

    /**
     * 아직 대기 중인 행만 잠가서 돌려준다. 다른 쪽(마감 정리 등)이 먼저 바꿨으면 null.
     * 그때 응답이 왔다면(늦게 온 응답) 비용이 아직 없는 행에 토큰·비용만 남긴다(누적 비용, F-032).
     */
    private Introduction pendingIntro(long introId, Usage usage) {
        Introduction intro = em.find(Introduction.class, introId, LockModeType.PESSIMISTIC_WRITE);
        if (intro == null) {
            return null;
        }
        if (intro.getAnalysisStatus() == AnalysisStatus.PENDING) {
            return intro;
        }
        if (usage != null && intro.getCostUsd() == null) {
            applyUsage(intro, usage);
            intro.setAnalyzedAt(clock.instant());
            intro.setUpdatedAt(clock.instant());
        }
        return null;
    }

    private void markShort(Introduction intro, AnalysisStatus status, ShortReason reason) {
        intro.setVolume(IntroVolume.SHORT);
        intro.setShortReason(reason);
        intro.setAnalysisStatus(status);
        intro.setUpdatedAt(clock.instant());
    }

    private static void applyUsage(Introduction intro, Usage usage) {
        intro.setInputTokens(Math.toIntExact(usage.inputTokens()));
        intro.setOutputTokens(Math.toIntExact(usage.outputTokens()));
        intro.setCostUsd(usage.cost());
    }

    /** 그날 대기 행을 모두 짧은 소개로 바꾼다. 바꾼 수. */
    private int sweepPending(long runId, AnalysisStatus status, ShortReason reason) {
        return Objects.requireNonNull(tx.execute(s -> {
            List<Introduction> pending = em.createQuery("""
                            select i from Introduction i where i.run.id = :runId and i.analysisStatus = :pending
                            order by i.rank""", Introduction.class)
                    .setParameter("runId", runId)
                    .setParameter("pending", AnalysisStatus.PENDING)
                    .setLockMode(LockModeType.PESSIMISTIC_WRITE)
                    .getResultList();
            pending.forEach(intro -> markShort(intro, status, reason));
            return pending.size();
        }));
    }

    // ── 입력 ───────────────────────────────────────────────

    private DailyRun loadRun(long runId) {
        DailyRun run = em.find(DailyRun.class, runId);
        if (run == null) {
            throw new IllegalArgumentException("daily_run이 없습니다: " + runId);
        }
        return run;
    }

    private Instant deadline(DailyRun run) {
        return ZonedDateTime.of(run.getRunDate(), properties.schedule().analyzeDeadline(), CoreConfiguration.ZONE)
                .toInstant();
    }

    /** 마감이 지났으면 true. {@code deadline}이 null(마감 끄기)이면 늘 false. */
    private boolean passed(Instant deadline) {
        return deadline != null && !clock.instant().isBefore(deadline);
    }

    /** 그날 누적 AI 비용 (02-architecture.md §4.2). */
    private BigDecimal spent(long runId) {
        BigDecimal sum = em.createQuery(
                        "select sum(i.costUsd) from Introduction i where i.run.id = :runId", BigDecimal.class)
                .setParameter("runId", runId)
                .getSingleResult();
        return sum == null ? BigDecimal.ZERO : sum;
    }

    /** 그날 대기 행마다 입력을 만든다 (순위순). */
    private List<Job> jobs(DailyRun run) {
        List<Introduction> pending = em.createQuery("""
                        select i from Introduction i join fetch i.repo
                        where i.run = :run and i.analysisStatus = :pending order by i.rank""", Introduction.class)
                .setParameter("run", run)
                .setParameter("pending", AnalysisStatus.PENDING)
                .getResultList();
        List<Job> jobs = new ArrayList<>();
        for (Introduction intro : pending) {
            AnalysisInput input = input(run, intro);
            jobs.add(new Job(intro.getId(), input.fullName(), prompt.request(input),
                    AnalysisPrompt.allowedEvidenceIds(input)));
        }
        return jobs;
    }

    AnalysisInput input(DailyRun run, Introduction intro) {
        Repo repo = intro.getRepo();
        Optional<TrendingEntry> entry = em.createQuery("""
                        select e from TrendingEntry e where e.snapshot.run = :run and e.repo = :repo""",
                        TrendingEntry.class)
                .setParameter("run", run)
                .setParameter("repo", repo)
                .getResultStream()
                .findFirst();
        Optional<RepoDetailSnapshot> today = history.of(repo, run).filter(RepoDetailSnapshot::isSuccess);
        boolean hasPrevious = history.previous(repo, run.getRunDate()).isPresent();
        List<AnalysisInput.ReleaseNote> releases = history.releasesToPass(repo, run).stream()
                .map(r -> new AnalysisInput.ReleaseNote(r.getTag(), r.getName(), r.getPublishedAt(), r.getBody()))
                .toList();
        return new AnalysisInput(
                repo.getFullName(),
                run.getRunDate(),
                intro.getRank(),
                intro.getPreviousRank(),
                entry.map(TrendingEntry::getDescription).orElse(null),
                entry.map(TrendingEntry::getLanguage).orElse(null),
                entry.map(TrendingEntry::getTodayStars).orElse(null),
                entry.map(TrendingEntry::getTotalStars).orElse(null),
                repo.getGithubCreatedAt(),
                today.map(RepoDetailSnapshot::getReadme).orElse(null),
                hasPrevious,
                hasPrevious ? today.map(RepoDetailSnapshot::getReadmeDiff).orElse(null) : null,
                hasPrevious ? today.map(RepoDetailSnapshot::getChangelogAdded).orElse(null) : null,
                releases);
    }

    private Usage usage(LlmResponse response) {
        GitjoopProperties.Llm llmProps = properties.llm();
        BigDecimal cost = llmProps.inputPricePerMtok().multiply(BigDecimal.valueOf(response.inputTokens()))
                .add(llmProps.outputPricePerMtok().multiply(BigDecimal.valueOf(response.outputTokens())))
                .divide(MILLION, 6, RoundingMode.HALF_UP);
        return new Usage(response.inputTokens(), response.outputTokens(), cost);
    }

    /** 레포 1개의 할 일. 입력은 트랜잭션 안에서 미리 만든다. */
    private record Job(long introId, String fullName, LlmRequest request, Set<String> allowedEvidenceIds) {}

    private enum Gate { CALL, SKIP, COST_LIMIT }

    private record Usage(long inputTokens, long outputTokens, BigDecimal cost) {}
}
