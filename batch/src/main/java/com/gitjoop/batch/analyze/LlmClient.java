package com.gitjoop.batch.analyze;

public interface LlmClient {

    LlmResponse complete(LlmRequest request);
}
