package com.gitjoop.batch.llm;

public record LlmRequest(String systemPrompt, String userPrompt, String jsonSchema, int maxTokens) {}
