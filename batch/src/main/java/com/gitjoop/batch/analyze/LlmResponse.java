package com.gitjoop.batch.analyze;

/**
 * @param text       응답 본문 (정형 출력이면 JSON 문자열)
 * @param stopReason 끝난 이유. REFUSAL·MAX_TOKENS면 짧은 소개로 저장한다 (F-024).
 *                   {@code model_context_window_exceeded}도 MAX_TOKENS로 돌려준다
 */
public record LlmResponse(String text, StopReason stopReason, long inputTokens, long outputTokens) {

    public enum StopReason {
        END_TURN,
        MAX_TOKENS,
        REFUSAL,
        OTHER
    }
}
