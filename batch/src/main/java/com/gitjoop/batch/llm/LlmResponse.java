package com.gitjoop.batch.llm;

import org.jspecify.annotations.Nullable;

public record LlmResponse(
        String text,
        StopReason stopReason,
        long inputTokens,
        long outputTokens,
        @Nullable String refusalCategory,
        @Nullable String refusalExplanation) {

    public LlmResponse(String text, StopReason stopReason, long inputTokens, long outputTokens) {
        this(text, stopReason, inputTokens, outputTokens, null, null);
    }

    public boolean refused() {
        return stopReason == StopReason.REFUSAL;
    }

    public enum StopReason {
        END_TURN,
        MAX_TOKENS,
        REFUSAL,
        SCHEMA_FAILED,
        OTHER
    }
}
