package com.gitjoop.batch.analyze;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import org.springframework.context.annotation.Profile;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;

/**
 * {@code local} 전용 가짜 {@link LlmClient} (05-tickets.md §3.2, 01-backend-setup.md §6.2).
 * Claude에 요청하지 않고, 전체 소개 JSON 스키마에 맞는 고정 응답 하나를 토큰 수 0으로 돌려준다.
 */
@Component
@Profile("local")
public class LocalLlmClient implements LlmClient {

    static final String RESPONSE_RESOURCE = "local/analyze/response.json";

    private final String response;

    public LocalLlmClient() {
        try (InputStream in = new ClassPathResource(RESPONSE_RESOURCE).getInputStream()) {
            this.response = new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException("local 가짜 AI 응답(" + RESPONSE_RESOURCE + ")을 읽을 수 없습니다.", e);
        }
    }

    @Override
    public LlmResponse complete(LlmRequest request) {
        return new LlmResponse(response, LlmResponse.StopReason.END_TURN, 0, 0);
    }
}
