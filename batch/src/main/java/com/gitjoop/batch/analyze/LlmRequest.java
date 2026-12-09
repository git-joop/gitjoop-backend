package com.gitjoop.batch.analyze;

public record LlmRequest(String systemPrompt, String userPrompt, String jsonSchema, int maxTokens) {}
