package com.gitjoop.batch.llm;

public record LlmRequest(String systemPrompt, String userPrompt, String jsonSchema, int maxTokens, Model model) {

    public enum Model {
        MAIN,
        FALLBACK
    }

    public LlmRequest(String systemPrompt, String userPrompt, String jsonSchema, int maxTokens) {
        this(systemPrompt, userPrompt, jsonSchema, maxTokens, Model.MAIN);
    }

    public LlmRequest toFallback() {
        return new LlmRequest(systemPrompt, userPrompt, jsonSchema, maxTokens, Model.FALLBACK);
    }
}
