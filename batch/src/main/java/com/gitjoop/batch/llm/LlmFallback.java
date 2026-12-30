package com.gitjoop.batch.llm;

import com.gitjoop.core.config.GitjoopProperties;
import java.util.Locale;
import java.util.Set;
import org.jspecify.annotations.Nullable;

public final class LlmFallback {

    static final Set<String> UNBILLED_CATEGORIES = Set.of("cyber", "cryptanalysis", "general_harms");

    private LlmFallback() {}

    public static boolean retries(LlmRequest request, LlmResponse response) {
        return response.refused() && request.model() == LlmRequest.Model.MAIN;
    }

    public static boolean billed(LlmResponse response) {
        if (!response.refused() || response.outputTokens() > 0) {
            return true;
        }
        String category = response.refusalCategory();
        return category != null
                && !category.isBlank()
                && !UNBILLED_CATEGORIES.contains(category.strip().toLowerCase(Locale.ROOT));
    }

    public static String modelId(LlmRequest.Model model, GitjoopProperties.Llm llm) {
        return model == LlmRequest.Model.FALLBACK ? llm.fallbackModel() : llm.model();
    }

    public static @Nullable String stopFailure(LlmResponse response) {
        return switch (response.stopReason()) {
            case REFUSAL -> "거절(" + LlmRefusal.categoryText(response.refusalCategory()) + ")";
            case MAX_TOKENS -> "응답이 MAX_TOKENS로 끝남";
            case SCHEMA_FAILED -> "응답이 정해진 형식에 맞지 않음 (schema_enforcement_failed)";
            case END_TURN, OTHER -> null;
        };
    }

    public static String afterRefusal(LlmRefusal refusal, GitjoopProperties.Llm llm, String fallbackFailure) {
        return refusal.describe() + " 뒤 " + llm.fallbackModel() + ": " + fallbackFailure;
    }

    public static String costLimitAfterRefusal(LlmRefusal refusal) {
        return refusal.describe() + " 뒤 비용 한도로 다시 요청하지 않음";
    }
}
