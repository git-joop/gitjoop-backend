package com.gitjoop.batch.analyze;

import com.anthropic.client.AnthropicClient;
import com.anthropic.core.JsonValue;
import com.anthropic.errors.AnthropicException;
import com.anthropic.errors.AnthropicServiceException;
import com.anthropic.models.messages.JsonOutputFormat;
import com.anthropic.models.messages.Message;
import com.anthropic.models.messages.MessageCreateParams;
import com.anthropic.models.messages.OutputConfig;
import com.anthropic.models.messages.StopReason;
import java.util.Map;
import java.util.stream.Collectors;
import tools.jackson.core.JacksonException;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

/**
 * Anthropic 공식 Java SDK로 Claude를 부르는 {@link LlmClient} (01-backend-setup.md §5.1, DEC-7, DEC-23).
 *
 * <ul>
 *   <li>모델·{@code effort}는 설정값. {@code effort}는 항상 명시한다.
 *   <li>정형 출력: 요청의 JSON 스키마를 {@code output_config.format}으로 보낸다.
 *   <li>재시도 없음: 클라이언트는 {@code maxRetries(0)}으로 만든다 ({@link AnthropicLlmClientConfiguration}).
 *   <li>서버 측 거절 대체 모델(fallbacks)은 쓰지 않는다. {@code refusal}은 짧은 소개로 저장한다 (F-024, DEC-14).
 * </ul>
 * SDK 오류는 모두 {@link LlmClientException}으로 바꾼다. 응답이 온 오류는 예외 메시지에 응답의 요청 ID({@code request-id})를
 * 넣는다 (BE-023). 호출 실패 로그는 {@link LlmAnalyzeStep}이 이 메시지로 남긴다.
 */
public class AnthropicLlmClient implements LlmClient {

    private static final JsonMapper JSON = JsonMapper.builder().build();

    private final AnthropicClient client;
    private final String model;
    private final OutputConfig.Effort effort;

    public AnthropicLlmClient(AnthropicClient client, String model, String effort) {
        this.client = client;
        this.model = model;
        this.effort = OutputConfig.Effort.of(effort);
    }

    @Override
    public LlmResponse complete(LlmRequest request) {
        MessageCreateParams params = params(request);
        Message message;
        try {
            message = client.messages().create(params);
        } catch (AnthropicException e) {
            throw new LlmClientException(failureMessage(e), e);
        } catch (RuntimeException e) {
            throw new LlmClientException("Claude 호출 실패: " + e, e);
        }
        String text = message.content().stream()
                .flatMap(block -> block.text().stream())
                .map(t -> t.text())
                .collect(Collectors.joining());
        LlmResponse.StopReason stop =
                message.stopReason().map(AnthropicLlmClient::stopReason).orElse(LlmResponse.StopReason.OTHER);
        return new LlmResponse(
                text, stop, message.usage().inputTokens(), message.usage().outputTokens());
    }

    /** 실패 메시지. 응답이 온 오류({@link AnthropicServiceException})는 HTTP 상태와 요청 ID(있으면)를 함께 적는다. */
    static String failureMessage(AnthropicException e) {
        if (e instanceof AnthropicServiceException service) {
            String requestId = service.requestId().filter(id -> !id.isBlank()).orElse("없음");
            return "Claude 호출 실패 (HTTP " + service.statusCode() + ", request-id " + requestId + "): " + e.getMessage();
        }
        return "Claude 호출 실패: " + e.getMessage();
    }

    MessageCreateParams params(LlmRequest request) {
        OutputConfig.Builder output = OutputConfig.builder().effort(effort);
        if (request.jsonSchema() != null) {
            output.format(JsonOutputFormat.builder()
                    .schema(schema(request.jsonSchema()))
                    .build());
        }
        MessageCreateParams.Builder builder = MessageCreateParams.builder()
                .model(model)
                .maxTokens(request.maxTokens())
                .outputConfig(output.build())
                .addUserMessage(request.userPrompt());
        if (request.systemPrompt() != null) {
            builder.system(request.systemPrompt());
        }
        return builder.build();
    }

    static JsonOutputFormat.Schema schema(String jsonSchema) {
        Map<String, Object> map;
        try {
            map = JSON.readValue(jsonSchema, new TypeReference<Map<String, Object>>() {});
        } catch (JacksonException e) {
            throw new IllegalArgumentException("JSON 스키마를 읽을 수 없습니다", e);
        }
        JsonOutputFormat.Schema.Builder schema = JsonOutputFormat.Schema.builder();
        map.forEach((key, value) -> schema.putAdditionalProperty(key, JsonValue.from(value)));
        return schema.build();
    }

    static LlmResponse.StopReason stopReason(StopReason reason) {
        if (StopReason.END_TURN.equals(reason) || StopReason.STOP_SEQUENCE.equals(reason)) {
            return LlmResponse.StopReason.END_TURN;
        }
        if (StopReason.MAX_TOKENS.equals(reason) || StopReason.MODEL_CONTEXT_WINDOW_EXCEEDED.equals(reason)) {
            return LlmResponse.StopReason.MAX_TOKENS;
        }
        if (StopReason.REFUSAL.equals(reason)) {
            return LlmResponse.StopReason.REFUSAL;
        }
        return LlmResponse.StopReason.OTHER;
    }
}
