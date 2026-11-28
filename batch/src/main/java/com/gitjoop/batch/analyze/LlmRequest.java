package com.gitjoop.batch.analyze;

/**
 * @param jsonSchema 정형 출력 JSON 스키마 (문자열)
 */
public record LlmRequest(String systemPrompt, String userPrompt, String jsonSchema, int maxTokens) {}
