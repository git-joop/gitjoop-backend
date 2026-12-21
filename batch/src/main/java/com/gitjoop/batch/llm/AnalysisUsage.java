package com.gitjoop.batch.llm;

import com.gitjoop.core.config.GitjoopProperties;
import java.math.BigDecimal;
import java.math.RoundingMode;
import org.jspecify.annotations.Nullable;

public record AnalysisUsage(
        long inputTokens,
        long outputTokens,
        BigDecimal cost,
        String rawOutput,
        String model,
        @Nullable LlmRefusal refusal) {

    private static final BigDecimal MILLION = BigDecimal.valueOf(1_000_000);
    private static final int SCALE = 6;

    public static AnalysisUsage of(LlmRequest.Model model, LlmResponse response, GitjoopProperties.Llm llm) {
        String modelId = LlmFallback.modelId(model, llm);
        LlmRefusal refusal = response.refused()
                ? new LlmRefusal(modelId, response.refusalCategory(), response.refusalExplanation())
                : null;
        return new AnalysisUsage(
                response.inputTokens(),
                response.outputTokens(),
                cost(model, response, llm),
                response.text(),
                modelId,
                refusal);
    }

    public AnalysisUsage then(AnalysisUsage next) {
        return new AnalysisUsage(
                inputTokens + next.inputTokens,
                outputTokens + next.outputTokens,
                cost.add(next.cost),
                next.rawOutput,
                next.model,
                refusal != null ? refusal : next.refusal);
    }

    private static BigDecimal cost(LlmRequest.Model model, LlmResponse response, GitjoopProperties.Llm llm) {
        if (!LlmFallback.billed(response)) {
            return BigDecimal.ZERO.setScale(SCALE);
        }
        boolean fallback = model == LlmRequest.Model.FALLBACK;
        BigDecimal input = fallback ? llm.fallbackInputPricePerMtok() : llm.inputPricePerMtok();
        BigDecimal output = fallback ? llm.fallbackOutputPricePerMtok() : llm.outputPricePerMtok();
        return input.multiply(BigDecimal.valueOf(response.inputTokens()))
                .add(output.multiply(BigDecimal.valueOf(response.outputTokens())))
                .divide(MILLION, SCALE, RoundingMode.HALF_UP);
    }
}
