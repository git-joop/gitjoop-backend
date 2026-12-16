package com.gitjoop.batch.llm;

public interface LlmClient {

    LlmResponse complete(LlmRequest request);
}
