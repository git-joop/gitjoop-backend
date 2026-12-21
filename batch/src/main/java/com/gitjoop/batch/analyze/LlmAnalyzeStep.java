package com.gitjoop.batch.analyze;

import com.gitjoop.batch.llm.AnalysisUsage;
import com.gitjoop.batch.llm.LlmClient;
import com.gitjoop.batch.llm.LlmFallback;
import com.gitjoop.batch.llm.LlmRefusal;
import com.gitjoop.batch.llm.LlmRequest;
import com.gitjoop.batch.llm.LlmResponse;
import com.gitjoop.core.config.CoreConfiguration;
import com.gitjoop.core.config.GitjoopProperties;
import com.gitjoop.core.intro.AnalysisStatus;
import com.gitjoop.core.intro.ShortReason;
import com.gitjoop.core.log.LogSafe;
import com.gitjoop.core.run.DailyRun;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZonedDateTime;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.CancellationException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

@Component
public class LlmAnalyzeStep implements AnalyzeStep {

    private static final Logger log = LoggerFactory.getLogger(LlmAnalyzeStep.class);

    static final long POLL_MILLIS = 50;

    private final LlmClient llm;
    private final AnalysisInputLoader inputs;
    private final IntroductionResultWriter writer;
    private final CostLimitAlerter costs;
    private final GitjoopProperties properties;
    private final Clock clock;
    private final int concurrency;
    private final boolean deadlineEnabled;
    private final Duration cancelGrace;

    LlmAnalyzeStep(
            LlmClient llm,
            AnalysisInputLoader inputs,
            IntroductionResultWriter writer,
            CostLimitAlerter costs,
            GitjoopProperties properties,
            Clock clock) {
        this.llm = llm;
        this.inputs = inputs;
        this.writer = writer;
        this.costs = costs;
        this.properties = properties;
        this.clock = clock;
        this.concurrency = Math.max(1, properties.analyze().concurrency());
        this.deadlineEnabled = properties.analyze().deadlineEnabled();
        this.cancelGrace = properties.analyze().cancelGrace();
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
            sweepFailed(runId);
            costs.alertIfOverLimit(runId, costs.spentInDb(runId));
            return;
        }
        Execution execution = new Execution(runId, deadline, costs.spentInDb(runId));
        execution.run(jobs);
        costs.alertIfOverLimit(runId, execution.spent());
    }

    private void sweepFailed(long runId) {
        int n = writer.sweepFailed(runId);
        if (n > 0) {
            log.warn("처리 중 오류로 남은 {}개를 AI 실패 짧은 소개로 바꿨습니다 (run {})", n, runId);
        }
    }

    private void settleUnchangedReturns(long runId) {
        int settled = 0;
        for (AnalysisInputLoader.Unchanged unchanged : inputs.unchangedReturns(runId)) {
            try {
                if (writer.saveNoChange(unchanged)) {
                    settled++;
                }
            } catch (RuntimeException e) {
                log.warn("변화 없는 다시 돌아온 레포 저장 중 오류 {}: {}", unchanged.fullName(), LogSafe.describe(e));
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
            ExecutorService workers = Executors.newFixedThreadPool(
                    Math.min(concurrency, jobs.size()), Thread.ofVirtual().factory());
            try {
                jobs.forEach(job -> workers.execute(() -> analyzeSafely(job)));
            } finally {
                // shutdownNow는 저장 중인 작업자까지 인터럽트해 저장 트랜잭션의 JDBC 연결을 끊는다.
                workers.shutdown();
            }
            while (!awaitWorkers(workers)) {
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
                awaitCancelled(workers);
            }
            if (aborted) {
                Thread.currentThread().interrupt();
                throw new CancellationException("AI 분석 단계가 중단되었습니다. 남은 대기 행은 그대로 둡니다 (run " + runId + ")");
            }
            if (passed(deadline)) {
                writer.sweepDeadlinePassed(runId);
            } else {
                sweepFailed(runId);
            }
        }

        private boolean awaitWorkers(ExecutorService workers) {
            try {
                return workers.awaitTermination(deadline == null ? Long.MAX_VALUE : POLL_MILLIS, TimeUnit.MILLISECONDS);
            } catch (InterruptedException e) {
                aborted = true;
                return true;
            }
        }

        private void awaitCancelled(ExecutorService workers) {
            try {
                if (!workers.awaitTermination(cancelGrace.toMillis(), TimeUnit.MILLISECONDS)) {
                    log.warn("취소한 AI 분석 작업이 {} 안에 끝나지 않았습니다 (run {})", cancelGrace, runId);
                }
            } catch (InterruptedException e) {
                aborted = true;
                interruptCalls();
            }
        }

        private synchronized void interruptCalls() {
            calling.forEach(Thread::interrupt);
        }

        private void analyzeSafely(AnalysisJob job) {
            if (aborted || cancelled) {
                return;
            }
            try {
                analyze(job);
            } catch (RuntimeException e) {
                log.warn("AI 분석 처리 중 오류 {}: {}", job.fullName(), LogSafe.describe(e));
            }
        }

        private void analyze(AnalysisJob job) {
            if (!admitted(job, null)) {
                return;
            }
            LlmRequest request = job.request();
            Attempt first = attempt(job, request, null);
            if (first == null) {
                return;
            }
            Attempt last = first;
            LlmRefusal refusal = null;
            if (LlmFallback.retries(request, first.response())) {
                refusal = Objects.requireNonNull(first.usage().refusal());
                log.info("AI가 거절해 다시 요청 모델로 1번 더 부릅니다 {}: {}", job.fullName(), refusal.describe());
                if (!admitted(job, first.usage())) {
                    return;
                }
                last = attempt(job, request.toFallback(), first.usage());
                if (last == null) {
                    return;
                }
            }
            AnalysisUsage usage = last.usage();
            switch (job.judge(last.response())) {
                case AnalysisVerdict.Full full -> writer.saveFull(job, full.output(), usage);
                case AnalysisVerdict.Returned returned -> writer.saveReturn(job, returned.output(), usage);
                case AnalysisVerdict.Failed failed -> {
                    String reason = refusal == null
                            ? failed.reason()
                            : LlmFallback.afterRefusal(refusal, properties.llm(), failed.reason());
                    log.warn("AI 실패로 짧은 소개로 저장합니다 {}: {}", job.fullName(), reason);
                    writer.toAiFailed(job, reason, usage);
                }
            }
        }

        private boolean admitted(AnalysisJob job, @Nullable AnalysisUsage usage) {
            return switch (beforeCall()) {
                case SKIP -> false;
                case DEADLINE_PASSED -> {
                    writer.toShort(job, AnalysisStatus.DEADLINE_PASSED, ShortReason.DEADLINE_PASSED, usage);
                    yield false;
                }
                case COST_LIMIT -> {
                    writer.toShort(job, AnalysisStatus.COST_LIMIT, ShortReason.COST_LIMIT, usage);
                    costs.alertIfOverLimit(runId, spent());
                    yield false;
                }
                case CALL -> true;
            };
        }

        private @Nullable Attempt attempt(AnalysisJob job, LlmRequest request, @Nullable AnalysisUsage before) {
            LlmResponse response;
            try {
                response = llm.complete(request);
            } catch (RuntimeException e) {
                saveFailure(job, e, before);
                return null;
            }
            Responded answered = responded(request.model(), response);
            AnalysisUsage usage = before == null ? answered.usage() : before.then(answered.usage());
            if (answered.late()) {
                writer.toShort(job, AnalysisStatus.DEADLINE_PASSED, ShortReason.DEADLINE_PASSED, usage);
                return null;
            }
            return new Attempt(response, usage);
        }

        private void saveFailure(AnalysisJob job, RuntimeException e, @Nullable AnalysisUsage before) {
            switch (failed()) {
                case ABORTED -> log.info("AI 분석 중단으로 호출이 취소되어 대기로 둡니다: {}", job.fullName());
                case DEADLINE_PASSED ->
                    writer.toShort(job, AnalysisStatus.DEADLINE_PASSED, ShortReason.DEADLINE_PASSED, before);
                case IN_TIME -> {
                    log.warn("AI 호출 실패 {}: {}", job.fullName(), LogSafe.describe(e));
                    LlmRefusal refusal = before == null ? null : before.refusal();
                    String reason = refusal == null
                            ? AnalysisVerdict.callFailure(e)
                            : LlmFallback.afterRefusal(refusal, properties.llm(), AnalysisVerdict.callFailure(e));
                    writer.toAiFailed(job, reason, before);
                }
            }
        }

        private synchronized Gate beforeCall() {
            if (aborted) {
                return Gate.SKIP;
            }
            if (cancelled || passed(deadline)) {
                return Gate.DEADLINE_PASSED;
            }
            if (costs.overLimit(spent)) {
                return Gate.COST_LIMIT;
            }
            calling.add(Thread.currentThread());
            return Gate.CALL;
        }

        private synchronized Responded responded(LlmRequest.Model model, LlmResponse response) {
            callEnded();
            AnalysisUsage usage = AnalysisUsage.of(model, response, properties.llm());
            spent = spent.add(usage.cost());
            return new Responded(usage, passed(deadline));
        }

        private synchronized CallFailure failed() {
            callEnded();
            if (aborted) {
                return CallFailure.ABORTED;
            }
            return passed(deadline) ? CallFailure.DEADLINE_PASSED : CallFailure.IN_TIME;
        }

        private void callEnded() {
            calling.remove(Thread.currentThread());
            Thread.interrupted();
        }

        synchronized BigDecimal spent() {
            return spent;
        }
    }

    private Instant deadline(DailyRun run) {
        return ZonedDateTime.of(run.getRunDate(), properties.schedule().analyzeDeadline(), CoreConfiguration.ZONE)
                .toInstant();
    }

    private boolean passed(@Nullable Instant deadline) {
        return deadline != null && !clock.instant().isBefore(deadline);
    }

    private record Responded(AnalysisUsage usage, boolean late) {}

    private record Attempt(LlmResponse response, AnalysisUsage usage) {}

    private enum Gate {
        CALL,
        SKIP,
        DEADLINE_PASSED,
        COST_LIMIT
    }

    private enum CallFailure {
        ABORTED,
        DEADLINE_PASSED,
        IN_TIME
    }
}
