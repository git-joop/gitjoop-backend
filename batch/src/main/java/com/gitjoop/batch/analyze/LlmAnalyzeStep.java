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
import java.util.List;
import java.util.Optional;
import java.util.Queue;
import java.util.concurrent.CancellationException;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * 4단계 AI 분석 (02-architecture.md §2.3, F-023, F-024, F-025, F-032, DEC-14). 이 클래스는 실행 흐름(동시 실행·07:50 마감
 * 감시·중단)만 맡는다. 입력 조립은 {@link AnalysisInputLoader}, 결과 저장은 {@link IntroductionResultWriter},
 * 비용 한도 알림은 {@link CostLimitAlerter}.
 *
 * <ul>
 *   <li><b>호출</b>: 가상 스레드 작업자들이 그날 대기({@code PENDING}) 행을 순위순으로 꺼내 동시에 부른다. 동시 호출 수는
 *       {@code gitjoop.analyze.concurrency}(기본 {@value #DEFAULT_CONCURRENCY}). 다시 요청하지 않는다.
 *   <li><b>실패</b>(호출 오류, JSON으로 읽을 수 없음, {@code refusal}·{@code max_tokens}): 짧은 소개 + {@link ShortReason#AI_FAILED}.
 *       응답이 왔으면 토큰·비용은 저장한다(누적 비용에 들어감).
 *   <li><b>비용 한도</b>(F-032): 호출 직전에 누적 비용(저장된 합 + 이번 실행에서 받은 비용)이 한도를 넘었으면 부르지 않고
 *       짧은 소개 + {@link ShortReason#COST_LIMIT}. 운영자 알림은 호출 직전과 단계 끝에서 확인한다(그날 1통).
 *   <li><b>07:50 마감</b>(F-025): 시각은 주입된 {@link Clock}에서만 읽는다. 마감 이후에 불리면 AI를 부르지 않고 대기 행을 모두
 *       짧은 소개 + {@link ShortReason#DEADLINE_PASSED}로 바꾼다. 실행 중 마감이 지나면 남은 작업을 취소(인터럽트)하고
 *       마감 뒤 응답은 버린다(토큰·비용은 남김). {@code gitjoop.analyze.deadline-enabled=false}이면 마감을 보지 않는다(local).
 *   <li><b>중단</b>: 부른 스레드가 인터럽트되면(앱 종료 등) 진행 중인 호출을 취소하고, 남은 행은 {@code PENDING}으로 둔 채
 *       {@link CancellationException}을 던진다(인터럽트 표시는 되살림). 다시 부르면 남은 행부터 이어서 한다(§2.3).
 * </ul>
 * {@code daily_run.status}는 바꾸지 않는다(BE-012). LlmClient를 감싸지 않고 규칙을 직접 지킨다(§3).
 */
@Component
public class LlmAnalyzeStep implements AnalyzeStep {

    private static final Logger log = LoggerFactory.getLogger(LlmAnalyzeStep.class);

    static final int DEFAULT_CONCURRENCY = 4;
    /** 마감 확인 간격. 응답이 모두 오면 바로 깨어난다. */
    static final long POLL_MILLIS = 50;
    /** 취소 뒤 작업이 정리되기를 기다리는 최대 시간의 기본값. */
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
    LlmAnalyzeStep(LlmClient llm, AnalysisInputLoader inputs, IntroductionResultWriter writer, CostLimitAlerter costs,
                   GitjoopProperties properties, Clock clock,
                   @Value("${gitjoop.analyze.concurrency:" + DEFAULT_CONCURRENCY + "}") int concurrency,
                   @Value("${gitjoop.analyze.deadline-enabled:true}") boolean deadlineEnabled) {
        this(llm, inputs, writer, costs, properties, clock, concurrency, deadlineEnabled, DEFAULT_CANCEL_GRACE);
    }

    /** 테스트용: {@code cancelGrace}를 줄인다. */
    LlmAnalyzeStep(LlmClient llm, AnalysisInputLoader inputs, IntroductionResultWriter writer, CostLimitAlerter costs,
                   GitjoopProperties properties, Clock clock, int concurrency, boolean deadlineEnabled,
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
        DailyRun loaded = inputs.run(runId);
        Instant deadline = deadlineEnabled ? deadline(loaded) : null; // null: 마감을 보지 않음
        if (passed(deadline)) {
            int n = writer.sweepPending(runId, AnalysisStatus.DEADLINE_PASSED, ShortReason.DEADLINE_PASSED);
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
        // 단계 끝: 마지막 레포로 한도를 넘어 남은 레포가 없어도 알린다 (F-032)
        costs.alertIfOverLimit(runId, execution.spent());
    }

    // ── 실행 1번 ───────────────────────────────────────────

    /** 한 번의 실행 상태. 비용 확인·저장은 {@code this}로 잠가 한 번에 하나씩 한다. */
    private final class Execution {
        private final long runId;
        private final Instant deadline;
        private BigDecimal spent;
        /** 부른 스레드가 인터럽트됨: 남은 행은 PENDING으로 둔다. */
        private volatile boolean aborted;
        /** 07:50 마감으로 취소함. */
        private volatile boolean cancelled;

        Execution(long runId, Instant deadline, BigDecimal spent) {
            this.runId = runId;
            this.deadline = deadline;
            this.spent = spent;
        }

        void run(List<AnalysisJob> jobs) {
            Queue<AnalysisJob> queue = new ConcurrentLinkedQueue<>(jobs); // 순위순으로 꺼낸다
            int workers = Math.min(concurrency, jobs.size());
            CountDownLatch done = new CountDownLatch(workers);
            ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor();
            try {
                for (int i = 0; i < workers; i++) {
                    executor.submit(() -> {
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
                    log.warn(aborted ? "AI 분석 단계가 인터럽트되어 진행 중인 호출을 취소합니다. 남은 행은 대기로 둡니다 (run {})"
                            : "07:50 마감이 지나 남은 AI 분석을 취소합니다 (run {})", runId);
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
            boolean late = passed(deadline); // 취소되었거나 처리 중 오류로 남은 대기 행
            writer.sweepPending(runId, late ? AnalysisStatus.DEADLINE_PASSED : AnalysisStatus.FAILED,
                    late ? ShortReason.DEADLINE_PASSED : ShortReason.AI_FAILED);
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

        private void analyzeSafely(AnalysisJob job) {
            try {
                Gate gate = beforeCall(job);
                if (gate == Gate.COST_LIMIT) {
                    // 모니터 밖에서 보낸다 (알림이 느려도 다른 작업자의 저장을 막지 않게)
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

        /** 호출해도 되면 CALL. 마감·비용 한도면 짧은 소개로 저장한다. 중단이면 행을 그대로 둔다. */
        private synchronized Gate beforeCall(AnalysisJob job) {
            if (aborted) {
                return Gate.SKIP;
            }
            if (passed(deadline) || (deadline != null && Thread.currentThread().isInterrupted())) {
                writer.toShort(job, AnalysisStatus.DEADLINE_PASSED, ShortReason.DEADLINE_PASSED, null);
                return Gate.SKIP;
            }
            if (Thread.currentThread().isInterrupted()) {
                return Gate.SKIP; // 마감을 보지 않을 때의 취소: 행은 그대로 둔다
            }
            if (costs.overLimit(spent)) {
                writer.toShort(job, AnalysisStatus.COST_LIMIT, ShortReason.COST_LIMIT, null);
                return Gate.COST_LIMIT;
            }
            return Gate.CALL;
        }

        synchronized BigDecimal spent() {
            return spent;
        }

        private synchronized void afterFailure(AnalysisJob job, RuntimeException e) {
            Thread.interrupted(); // 취소 인터럽트가 DB 저장을 방해하지 않게
            if (aborted) {
                log.info("AI 분석 중단으로 호출이 취소되어 대기로 둡니다: {}", job.fullName());
                return;
            }
            if (passed(deadline)) {
                writer.toShort(job, AnalysisStatus.DEADLINE_PASSED, ShortReason.DEADLINE_PASSED, null);
                return;
            }
            log.warn("AI 호출 실패 {}: {}", job.fullName(), e.getMessage());
            writer.toShort(job, AnalysisStatus.FAILED, ShortReason.AI_FAILED, null);
        }

        private synchronized void afterResponse(AnalysisJob job, LlmResponse response) {
            Thread.interrupted();
            AnalysisUsage usage = AnalysisUsage.of(response, properties.llm());
            spent = spent.add(usage.cost());
            if (passed(deadline)) {
                writer.toShort(job, AnalysisStatus.DEADLINE_PASSED, ShortReason.DEADLINE_PASSED, usage);
                return;
            }
            if (response.stopReason() == LlmResponse.StopReason.REFUSAL
                    || response.stopReason() == LlmResponse.StopReason.MAX_TOKENS) {
                log.warn("AI 응답이 {}로 끝나 짧은 소개로 저장합니다: {}", response.stopReason(), job.fullName());
                writer.toShort(job, AnalysisStatus.FAILED, ShortReason.AI_FAILED, usage);
                return;
            }
            Optional<AnalysisOutput> output = AnalysisOutput.parse(response.text());
            if (output.isEmpty()) {
                log.warn("AI 응답을 정해진 JSON으로 읽을 수 없어 짧은 소개로 저장합니다: {}", job.fullName());
                writer.toShort(job, AnalysisStatus.FAILED, ShortReason.AI_FAILED, usage);
                return;
            }
            writer.saveFull(job, output.get(), usage);
        }
    }

    private Instant deadline(DailyRun run) {
        return ZonedDateTime.of(run.getRunDate(), properties.schedule().analyzeDeadline(), CoreConfiguration.ZONE)
                .toInstant();
    }

    /** 마감이 지났으면 true. {@code deadline}이 null(마감 끄기)이면 늘 false. */
    private boolean passed(Instant deadline) {
        return deadline != null && !clock.instant().isBefore(deadline);
    }

    private enum Gate { CALL, SKIP, COST_LIMIT }
}
