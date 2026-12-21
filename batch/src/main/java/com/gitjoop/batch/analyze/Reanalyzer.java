package com.gitjoop.batch.analyze;

import com.gitjoop.batch.llm.AnalysisUsage;
import com.gitjoop.batch.llm.LlmClient;
import com.gitjoop.batch.llm.LlmFallback;
import com.gitjoop.batch.llm.LlmRefusal;
import com.gitjoop.batch.llm.LlmRequest;
import com.gitjoop.batch.llm.LlmResponse;
import com.gitjoop.core.config.GitjoopProperties;
import com.gitjoop.core.log.LogSafe;
import java.util.Objects;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

@Component
public class Reanalyzer {

    private static final Logger log = LoggerFactory.getLogger(Reanalyzer.class);

    public enum Outcome {
        DONE,
        AI_FAILED
    }

    public enum Availability {
        READY,
        NO_DETAIL,
        NOT_ANALYZABLE
    }

    private final LlmClient llm;
    private final AnalysisInputLoader inputs;
    private final IntroductionResultWriter writer;
    private final CostLimitAlerter costs;
    private final GitjoopProperties properties;

    Reanalyzer(
            LlmClient llm,
            AnalysisInputLoader inputs,
            IntroductionResultWriter writer,
            CostLimitAlerter costs,
            GitjoopProperties properties) {
        this.llm = llm;
        this.inputs = inputs;
        this.writer = writer;
        this.costs = costs;
        this.properties = properties;
    }

    public Availability availability(long introId) {
        return inputs.reanalysis(introId).availability();
    }

    public Optional<LlmRequest> request(long introId) {
        return Optional.ofNullable(inputs.reanalysis(introId).job()).map(AnalysisJob::request);
    }

    public boolean overCostLimit(long runId) {
        return costs.overLimit(costs.spentInDb(runId));
    }

    public Outcome reanalyze(long introId) {
        AnalysisInputLoader.Reanalysis target = inputs.reanalysis(introId);
        AnalysisJob job = Optional.ofNullable(target.job())
                .orElseThrow(
                        () -> new IllegalStateException("다시 분석할 입력이 없습니다(" + target.availability() + "): " + introId));
        GitjoopProperties.Llm llmSettings = properties.llm();
        LlmRequest request = job.request();
        LlmResponse response;
        try {
            response = llm.complete(request);
        } catch (RuntimeException e) {
            log.warn("다시 분석 AI 호출 실패 {}: {}", job.fullName(), LogSafe.describe(e));
            writer.saveReanalysisFailure(job, AnalysisVerdict.callFailure(e), null);
            return Outcome.AI_FAILED;
        }
        AnalysisUsage usage = AnalysisUsage.of(request.model(), response, llmSettings);
        LlmRefusal refusal = null;
        if (LlmFallback.retries(request, response)) {
            refusal = Objects.requireNonNull(usage.refusal());
            if (costs.overLimit(costs.spentOnDayOf(introId).add(usage.cost()))) {
                String reason = LlmFallback.costLimitAfterRefusal(refusal);
                log.warn("다시 분석 AI 실패 {}: {}", job.fullName(), reason);
                writer.saveReanalysisFailure(job, reason, usage);
                return Outcome.AI_FAILED;
            }
            LlmRequest fallback = request.toFallback();
            try {
                response = llm.complete(fallback);
            } catch (RuntimeException e) {
                log.warn("다시 분석 다시 요청 호출 실패 {}: {}", job.fullName(), LogSafe.describe(e));
                writer.saveReanalysisFailure(
                        job, LlmFallback.afterRefusal(refusal, llmSettings, AnalysisVerdict.callFailure(e)), usage);
                return Outcome.AI_FAILED;
            }
            usage = usage.then(AnalysisUsage.of(fallback.model(), response, llmSettings));
        }
        return switch (job.judge(response)) {
            case AnalysisVerdict.Full full -> {
                writer.saveReanalysis(job, full.output(), usage);
                log.info("다시 분석 성공 {}", job.fullName());
                yield Outcome.DONE;
            }
            case AnalysisVerdict.Returned returned -> {
                writer.saveReturnReanalysis(job, returned.output(), usage);
                log.info("다시 분석 성공(다시 돌아온 소개) {}", job.fullName());
                yield Outcome.DONE;
            }
            case AnalysisVerdict.Failed failed -> {
                String reason = refusal == null
                        ? failed.reason()
                        : LlmFallback.afterRefusal(refusal, llmSettings, failed.reason());
                log.warn("다시 분석 AI 실패 {}: {}", job.fullName(), reason);
                writer.saveReanalysisFailure(job, reason, usage);
                yield Outcome.AI_FAILED;
            }
        };
    }
}
