package com.gitjoop.batch.analyze;

/**
 * LLM 호출 (01-backend-setup.md §5.1). 구현은 BE-005(Anthropic Java SDK, maxRetries(0)).
 * SDK 고유 객체를 밖으로 내보내지 않는다. 호출 실패는 {@link LlmClientException}.
 */
public interface LlmClient {

    LlmResponse complete(LlmRequest request);
}
