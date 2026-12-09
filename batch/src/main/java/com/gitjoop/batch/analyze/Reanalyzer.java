package com.gitjoop.batch.analyze;

import com.gitjoop.core.config.GitjoopProperties;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * 관리 페이지가 레포 1개의 AI 입력을 보고 다시 분석하는 자리 (02-architecture.md §6.5 A4·다시 분석, F-036, F-038).
 * AI 분석 단계와 같은 입력({@link AnalysisInputLoader} + {@link AnalysisPrompt}, 지금 설정값), 같은 응답 판정
 * ({@link AnalysisVerdict}), 같은 비용 계산({@link AnalysisUsage})을 쓰도록 {@code analyze} 패키지 밖에 여는 진입점이다.
 *
 * <p>날짜 잠금·그날 상태·상세 수집 여부 확인과 결과 enum 바꾸기는 부르는 쪽({@code batch.admin})이 한다. 이 클래스는
 * 07:50 마감을 보지 않고, 다시 요청하지 않으며, 운영자 알림(비용 한도 포함)을 보내지 않는다. LlmClient를 감싸지 않는다(§3).
 */
@Component
public class Reanalyzer {

    private static final Logger log = LoggerFactory.getLogger(Reanalyzer.class);

    /** 다시 분석 결과. */
    public enum Outcome {
        /** 전체 소개로 저장함. */
        DONE,
        /** 호출 오류·{@code refusal}·{@code max_tokens}·읽을 수 없음. 소개 내용·분량은 그대로이고 실패 이유만 바뀜. */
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

    /**
     * 그 소개 행에 AI 분석 단계가 보낼 요청(시스템·사용자 프롬프트). 소개 행이 없거나 그날 상세 수집이 성공하지 않았으면 빈 값.
     */
    public Optional<LlmRequest> request(long introId) {
        return inputs.jobWithDetail(introId).map(AnalysisJob::request);
    }

    /** 그날 누적 AI 비용(저장된 소개 행 비용 합)이 하루 한도를 넘었으면 {@code true}. 같으면 넘지 않음 (F-032). */
    public boolean overCostLimit(long runId) {
        return costs.overLimit(costs.spentInDb(runId));
    }

    /**
     * 그 소개 행을 AI로 1번 다시 분석하고 저장한다(마감 없음, 재요청 없음). 응답이 왔으면 성공·실패 모두 토큰·비용을 그 행에
     * 더하고 본문을 바꾼다.
     *
     * @throws IllegalStateException 소개 행이 없거나 그날 상세 수집이 성공하지 않았을 때(부르는 쪽이 먼저 거름)
     */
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
