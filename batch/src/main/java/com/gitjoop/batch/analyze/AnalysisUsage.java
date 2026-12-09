package com.gitjoop.batch.analyze;

import com.gitjoop.core.config.GitjoopProperties;
import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * 도착한 AI 응답 1번의 토큰·비용(달러, 소수 6자리)과 본문. 비용을 남길 때 본문도 함께 {@code ai_raw_output}에 남긴다 (F-036).
 */
record AnalysisUsage(long inputTokens, long outputTokens, BigDecimal cost, String rawOutput) {

    private static final BigDecimal MILLION = BigDecimal.valueOf(1_000_000);

    /** 응답 토큰 수와 백만 토큰당 가격({@code gitjoop.llm.*-price-per-mtok})으로 비용을 계산한다. */
    static AnalysisUsage of(LlmResponse response, GitjoopProperties.Llm prices) {
        BigDecimal cost = prices.inputPricePerMtok()
                .multiply(BigDecimal.valueOf(response.inputTokens()))
                .add(prices.outputPricePerMtok().multiply(BigDecimal.valueOf(response.outputTokens())))
                .divide(MILLION, 6, RoundingMode.HALF_UP);
        return new AnalysisUsage(response.inputTokens(), response.outputTokens(), cost, response.text());
    }
}
