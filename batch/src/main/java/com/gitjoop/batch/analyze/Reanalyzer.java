package com.gitjoop.batch.analyze;

import com.gitjoop.core.config.GitjoopProperties;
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

    public Optional<LlmRequest> request(long introId) {
        return inputs.jobWithDetail(introId).map(AnalysisJob::request);
    }

    public boolean overCostLimit(long runId) {
        return costs.overLimit(costs.spentInDb(runId));
    }

    public Outcome reanalyze(long introId) {
        AnalysisJob job = inputs.jobWithDetail(introId)
                .orElseThrow(() -> new IllegalStateException("다시 분석할 입력이 없습니다(상세 수집 실패 또는 소개 행 없음): " + introId));
        LlmResponse response;
        try {
            response = llm.complete(job.request());
        } catch (RuntimeException e) {
            log.warn("다시 분석 AI 호출 실패 {}: {}", job.fullName(), e.getMessage());
            writer.saveReanalysisFailure(job, AnalysisVerdict.callFailure(e), null);
            return Outcome.AI_FAILED;
        }
        AnalysisUsage usage = AnalysisUsage.of(response, properties.llm());
        return switch (AnalysisVerdict.judge(response)) {
            case AnalysisVerdict.Full full -> {
                writer.saveReanalysis(job, full.output(), usage);
                log.info("다시 분석 성공 {}", job.fullName());
                yield Outcome.DONE;
            }
            case AnalysisVerdict.Failed failed -> {
                log.warn("다시 분석 AI 실패 {}: {}", job.fullName(), failed.reason());
                writer.saveReanalysisFailure(job, failed.reason(), usage);
                yield Outcome.AI_FAILED;
            }
        };
    }
}
