package com.gitjoop.batch.analyze;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import org.springframework.context.annotation.Profile;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;

@Component
@Profile("local")
public class LocalLlmClient implements LlmClient {

    static final String RESPONSE_RESOURCE = "local/analyze/response.json";
    static final String DESCRIBE_RESPONSE_RESOURCE = "local/describe/response.json";
    static final String JUDGE_RESPONSE_RESOURCE = "local/describe/judge.json";

    private final String response;
    private final String describeResponse;
    private final String judgeResponse;

    public LocalLlmClient() {
        this.response = read(RESPONSE_RESOURCE);
        this.describeResponse = read(DESCRIBE_RESPONSE_RESOURCE);
        this.judgeResponse = read(JUDGE_RESPONSE_RESOURCE);
    }

    @Override
    public LlmResponse complete(LlmRequest request) {
        String text = response;
        if (request.jsonSchema().contains("\"affects\"")) {
            text = judgeResponse;
        } else if (request.jsonSchema().contains("\"changeNote\"")) {
            text = describeResponse;
        }
        return new LlmResponse(text, LlmResponse.StopReason.END_TURN, 0, 0);
    }

    private static String read(String resource) {
        try (InputStream in = new ClassPathResource(resource).getInputStream()) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException("local 가짜 AI 응답(" + resource + ")을 읽을 수 없습니다.", e);
        }
    }
}
