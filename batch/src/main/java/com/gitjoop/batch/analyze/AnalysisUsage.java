package com.gitjoop.batch.analyze;

import com.gitjoop.core.config.GitjoopProperties;
import java.math.BigDecimal;
import java.math.RoundingMode;

/** AI 응답 1번의 토큰과 비용(달러, 소수 6자리). */
record AnalysisUsage(long inputTokens, long outputTokens, BigDecimal cost) {

    private static final BigDecimal MILLION = BigDecimal.valueOf(1_000_000);

    /** 응답 토큰 수와 백만 토큰당 가격({@code gitjoop.llm.*-price-per-mtok})으로 비용을 계산한다. */
    static AnalysisUsage of(LlmResponse response, GitjoopProperties.Llm prices) {
        BigDecimal cost = prices.inputPricePerMtok().multiply(BigDecimal.valueOf(response.inputTokens()))
                .add(prices.outputPricePerMtok().multiply(BigDecimal.valueOf(response.outputTokens())))
                .divide(MILLION, 6, RoundingMode.HALF_UP);
        return new AnalysisUsage(response.inputTokens(), response.outputTokens(), cost);
    }
}
