package com.gitjoop.batch.analyze;

public record LlmResponse(String text, StopReason stopReason, long inputTokens, long outputTokens) {

    public enum StopReason {
        END_TURN,
        MAX_TOKENS,
        REFUSAL,
        OTHER
    }
}
