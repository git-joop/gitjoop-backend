package com.gitjoop.batch.analyze;

import com.gitjoop.core.config.GitjoopProperties;
import java.math.BigDecimal;
import java.math.RoundingMode;

public record AnalysisUsage(long inputTokens, long outputTokens, BigDecimal cost, String rawOutput) {

    private static final BigDecimal MILLION = BigDecimal.valueOf(1_000_000);

    public static AnalysisUsage of(LlmResponse response, GitjoopProperties.Llm prices) {
        BigDecimal cost = prices.inputPricePerMtok()
                .multiply(BigDecimal.valueOf(response.inputTokens()))
                .add(prices.outputPricePerMtok().multiply(BigDecimal.valueOf(response.outputTokens())))
                .divide(MILLION, 6, RoundingMode.HALF_UP);
        return new AnalysisUsage(response.inputTokens(), response.outputTokens(), cost, response.text());
    }
}
