package com.gitjoop.batch.llm;

import com.anthropic.client.AnthropicClient;
import com.anthropic.core.JsonValue;
import com.anthropic.errors.AnthropicException;
import com.anthropic.errors.AnthropicServiceException;
import com.anthropic.models.messages.JsonOutputFormat;
import com.anthropic.models.messages.Message;
import com.anthropic.models.messages.MessageCreateParams;
import com.anthropic.models.messages.OutputConfig;
import com.anthropic.models.messages.RefusalStopDetails;
import com.anthropic.models.messages.StopReason;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;
import tools.jackson.core.JacksonException;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

public class AnthropicLlmClient implements LlmClient {

    private static final JsonMapper JSON = JsonMapper.builder().build();

    private static final StopReason SCHEMA_ENFORCEMENT_FAILED = StopReason.of("schema_enforcement_failed");

    private final AnthropicClient client;
    private final String model;
    private final String fallbackModel;
    private final OutputConfig.Effort effort;

    public AnthropicLlmClient(AnthropicClient client, String model, String fallbackModel, String effort) {
        this.client = client;
        this.model = model;
        this.fallbackModel = fallbackModel;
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
        Optional<RefusalStopDetails> details = message.stopDetails();
        return new LlmResponse(
                text,
                stop,
                message.usage().inputTokens(),
                message.usage().outputTokens(),
                details.flatMap(RefusalStopDetails::category)
                        .flatMap(category -> category._value().asString())
                        .orElse(null),
                details.flatMap(RefusalStopDetails::explanation).orElse(null));
    }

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
                .model(request.model() == LlmRequest.Model.FALLBACK ? fallbackModel : model)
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
        if (SCHEMA_ENFORCEMENT_FAILED.equals(reason)) {
            return LlmResponse.StopReason.SCHEMA_FAILED;
        }
        return LlmResponse.StopReason.OTHER;
    }
}
