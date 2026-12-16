package com.gitjoop.batch.analyze;

import com.gitjoop.core.config.CoreConfiguration;
import com.gitjoop.core.config.GitjoopProperties;
import com.gitjoop.core.intro.AnalysisStatus;
import com.gitjoop.core.intro.ShortReason;
import com.gitjoop.core.run.DailyRun;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZonedDateTime;
import java.util.HashSet;
import java.util.List;
import java.util.Queue;
import java.util.Set;
import java.util.concurrent.CancellationException;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Component
public class LlmAnalyzeStep implements AnalyzeStep {

    private static final Logger log = LoggerFactory.getLogger(LlmAnalyzeStep.class);

    static final int DEFAULT_CONCURRENCY = 4;
    static final long POLL_MILLIS = 50;
    static final Duration DEFAULT_CANCEL_GRACE = Duration.ofSeconds(10);

    private final LlmClient llm;
    private final AnalysisInputLoader inputs;
    private final IntroductionResultWriter writer;
    private final CostLimitAlerter costs;
    private final GitjoopProperties properties;
    private final Clock clock;
    private final int concurrency;
    private final boolean deadlineEnabled;
    private final Duration cancelGrace;

    @Autowired
    LlmAnalyzeStep(
            LlmClient llm,
            AnalysisInputLoader inputs,
            IntroductionResultWriter writer,
            CostLimitAlerter costs,
            GitjoopProperties properties,
            Clock clock,
            @Value("${gitjoop.analyze.concurrency:" + DEFAULT_CONCURRENCY + "}") int concurrency,
            @Value("${gitjoop.analyze.deadline-enabled:true}") boolean deadlineEnabled) {
        this(llm, inputs, writer, costs, properties, clock, concurrency, deadlineEnabled, DEFAULT_CANCEL_GRACE);
    }

    LlmAnalyzeStep(
            LlmClient llm,
            AnalysisInputLoader inputs,
            IntroductionResultWriter writer,
            CostLimitAlerter costs,
            GitjoopProperties properties,
            Clock clock,
            int concurrency,
            boolean deadlineEnabled,
            Duration cancelGrace) {
        this.llm = llm;
        this.inputs = inputs;
        this.writer = writer;
        this.costs = costs;
        this.properties = properties;
        this.clock = clock;
        this.concurrency = Math.max(1, concurrency);
        this.deadlineEnabled = deadlineEnabled;
        this.cancelGrace = cancelGrace;
    }

    @Override
    public void run(long runId) {
        run(runId, true);
    }

    @Override
    public void run(long runId, boolean deadline) {
        DailyRun loaded = inputs.run(runId);
        Instant cutoff = deadline && deadlineEnabled ? deadline(loaded) : null;
        runWithCutoff(runId, cutoff);
    }

    private void runWithCutoff(long runId, @Nullable Instant deadline) {
        settleUnchangedReturns(runId);
        if (passed(deadline)) {
            int n = writer.sweepDeadlinePassed(runId);
            log.info("07:50 마감 이후라 AI를 부르지 않고 {}개를 짧은 소개로 바꿨습니다 (run {})", n, runId);
            costs.alertIfOverLimit(runId, costs.spentInDb(runId));
            return;
        }
        List<AnalysisJob> jobs = inputs.jobs(runId);
        if (jobs.isEmpty()) {
            costs.alertIfOverLimit(runId, costs.spentInDb(runId));
            return;
        }
        Execution execution = new Execution(runId, deadline, costs.spentInDb(runId));
        execution.run(jobs);
        costs.alertIfOverLimit(runId, execution.spent());
    }

    private void settleUnchangedReturns(long runId) {
        int settled = 0;
        for (AnalysisInputLoader.Unchanged unchanged : inputs.unchangedReturns(runId)) {
            try {
                if (writer.saveNoChange(unchanged)) {
                    settled++;
                }
            } catch (RuntimeException e) {
                log.warn("변화 없는 다시 돌아온 레포 저장 중 오류 {}: {}", unchanged.fullName(), e.toString());
            }
        }
        if (settled > 0) {
            log.info("마지막 소개 뒤 변화가 없는 다시 돌아온 레포 {}개는 AI를 부르지 않았습니다 (run {})", settled, runId);
        }
    }

    private final class Execution {
        private final long runId;
        private final @Nullable Instant deadline;
        private BigDecimal spent;
        private final Set<Thread> calling = new HashSet<>();
        private volatile boolean aborted;
        private volatile boolean cancelled;

        Execution(long runId, @Nullable Instant deadline, BigDecimal spent) {
            this.runId = runId;
            this.deadline = deadline;
            this.spent = spent;
        }

        void run(List<AnalysisJob> jobs) {
            Queue<AnalysisJob> queue = new ConcurrentLinkedQueue<>(jobs);
            int workers = Math.min(concurrency, jobs.size());
            CountDownLatch done = new CountDownLatch(workers);
            ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor();
            try {
                for (int i = 0; i < workers; i++) {
                    executor.execute(() -> {
                        try {
                            AnalysisJob job;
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
                if (aborted || cancelled) {
                    log.warn(
                            aborted
                                    ? "AI 분석 단계가 인터럽트되어 진행 중인 호출을 취소합니다. 남은 행은 대기로 둡니다 (run {})"
                                    : "07:50 마감이 지나 남은 AI 분석을 취소합니다 (run {})",
                            runId);
                    interruptCalls();
                }
            } finally {
                // shutdownNow는 저장 중인 작업자까지 인터럽트해 저장 트랜잭션의 JDBC 연결을 끊는다.
                executor.shutdown();
                awaitTermination(executor);
            }
            if (aborted) {
                Thread.currentThread().interrupt();
                throw new CancellationException("AI 분석 단계가 중단되었습니다. 남은 대기 행은 그대로 둡니다 (run " + runId + ")");
            }
            if (passed(deadline)) {
                writer.sweepDeadlinePassed(runId);
            } else {
                int n = writer.sweepFailed(runId);
                if (n > 0) {
                    log.warn("처리 중 오류로 남은 {}개를 AI 실패 짧은 소개로 바꿨습니다 (run {})", n, runId);
                }
            }
        }

        private boolean stopping() {
            return aborted || cancelled || Thread.currentThread().isInterrupted();
        }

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

        private synchronized void interruptCalls() {
            calling.forEach(Thread::interrupt);
        }

        private void awaitTermination(ExecutorService executor) {
            try {
                if (!executor.awaitTermination(cancelGrace.toMillis(), TimeUnit.MILLISECONDS)) {
                    log.warn("취소한 AI 분석 작업이 {} 안에 끝나지 않았습니다 (run {})", cancelGrace, runId);
                }
            } catch (InterruptedException e) {
                aborted = true;
                interruptCalls();
            }
        }

        private void analyzeSafely(AnalysisJob job) {
            try {
                Gate gate = beforeCall(job);
                if (gate == Gate.COST_LIMIT) {
                    // 알림은 모니터 밖에서 보내 느린 알림이 다른 작업자의 저장을 막지 않게 한다.
                    costs.alertIfOverLimit(runId, spent());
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

        private synchronized Gate beforeCall(AnalysisJob job) {
            if (aborted) {
                return Gate.SKIP;
            }
            if (cancelled || passed(deadline)) {
                writer.toShort(job, AnalysisStatus.DEADLINE_PASSED, ShortReason.DEADLINE_PASSED, null);
                return Gate.SKIP;
            }
            if (costs.overLimit(spent)) {
                writer.toShort(job, AnalysisStatus.COST_LIMIT, ShortReason.COST_LIMIT, null);
                return Gate.COST_LIMIT;
            }
            calling.add(Thread.currentThread());
            return Gate.CALL;
        }

        private void callEnded() {
            calling.remove(Thread.currentThread());
            Thread.interrupted();
        }

        synchronized BigDecimal spent() {
            return spent;
        }

        private synchronized void afterFailure(AnalysisJob job, RuntimeException e) {
            callEnded();
            if (aborted) {
                log.info("AI 분석 중단으로 호출이 취소되어 대기로 둡니다: {}", job.fullName());
                return;
            }
            if (passed(deadline)) {
                writer.toShort(job, AnalysisStatus.DEADLINE_PASSED, ShortReason.DEADLINE_PASSED, null);
                return;
            }
            log.warn("AI 호출 실패 {}: {}", job.fullName(), e.getMessage());
            writer.toAiFailed(job, AnalysisVerdict.callFailure(e), null);
        }

        private synchronized void afterResponse(AnalysisJob job, LlmResponse response) {
            callEnded();
            AnalysisUsage usage = AnalysisUsage.of(response, properties.llm());
            spent = spent.add(usage.cost());
            if (passed(deadline)) {
                writer.toShort(job, AnalysisStatus.DEADLINE_PASSED, ShortReason.DEADLINE_PASSED, usage);
                return;
            }
            switch (job.judge(response)) {
                case AnalysisVerdict.Full full -> writer.saveFull(job, full.output(), usage);
                case AnalysisVerdict.Returned returned -> writer.saveReturn(job, returned.output(), usage);
                case AnalysisVerdict.Failed failed -> {
                    log.warn("AI 실패로 짧은 소개로 저장합니다 {}: {}", job.fullName(), failed.reason());
                    writer.toAiFailed(job, failed.reason(), usage);
                }
            }
        }
    }

    private Instant deadline(DailyRun run) {
        return ZonedDateTime.of(run.getRunDate(), properties.schedule().analyzeDeadline(), CoreConfiguration.ZONE)
                .toInstant();
    }

    private boolean passed(@Nullable Instant deadline) {
        return deadline != null && !clock.instant().isBefore(deadline);
    }

    private enum Gate {
        CALL,
        SKIP,
        COST_LIMIT
    }
}
