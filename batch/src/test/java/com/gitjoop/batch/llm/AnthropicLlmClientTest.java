package com.gitjoop.batch.llm;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.anthropic.client.AnthropicClient;
import com.anthropic.client.okhttp.AnthropicOkHttpClient;
import com.gitjoop.batch.analyze.AnalysisInput;
import com.gitjoop.batch.analyze.AnalysisOutput;
import com.gitjoop.batch.analyze.AnalysisPrompt;
import com.gitjoop.batch.analyze.ScriptedLlmClient;
import com.gitjoop.core.testsupport.TestGitjoopProperties;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.LocalDate;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

/**
 * 실제 {@link AnthropicLlmClient}가 SDK로 보내는 요청과 응답 해석 (01-backend-setup.md §5.1).
 * Claude 대신 이 테스트 안의 localhost HTTP 서버에 보낸다(외부 요청 없음).
 */
class AnthropicLlmClientTest {

    static final JsonMapper JSON = JsonMapper.builder().build();

    HttpServer server;
    final List<String> bodies = new CopyOnWriteArrayList<>();
    final AtomicInteger hits = new AtomicInteger();
    final AtomicReference<String> nextBody = new AtomicReference<>();
    final AtomicInteger nextStatus = new AtomicInteger(200);
    final AtomicReference<String> nextRequestId = new AtomicReference<>();

    @BeforeEach
    void start() throws IOException {
        server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.createContext("/v1/messages", exchange -> {
            hits.incrementAndGet();
            bodies.add(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            byte[] body = nextBody.get().getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            if (nextRequestId.get() != null) {
                exchange.getResponseHeaders().add("request-id", nextRequestId.get());
            }
            exchange.sendResponseHeaders(nextStatus.get(), body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        server.start();
    }

    @AfterEach
    void stop() {
        server.stop(0);
    }

    AnthropicLlmClient client() {
        return new AnthropicLlmClient(
                AnthropicOkHttpClient.builder()
                        .baseUrl("http://localhost:" + server.getAddress().getPort())
                        .apiKey("test-anthropic-key")
                        .maxRetries(0)
                        .timeout(Duration.ofSeconds(10))
                        .build(),
                "claude-opus-5-5",
                "claude-opus-4-8",
                "low");
    }

    static String message(String stopReason, String text) {
        return """
                {"id":"msg_1","type":"message","role":"assistant","model":"claude-opus-5-5",
                 "content":[{"type":"text","text":%s}],
                 "stop_reason":"%s","stop_sequence":null,
                 "usage":{"input_tokens":1234,"output_tokens":567}}""".formatted(JSON.writeValueAsString(text), stopReason);
    }

    LlmRequest request() {
        return new AnalysisPrompt(20_000)
                .request(new AnalysisInput(
                        "octo/cat",
                        LocalDate.of(2026, 11, 25),
                        1,
                        null,
                        null,
                        null,
                        10,
                        20,
                        null,
                        "# README",
                        List.of(),
                        false,
                        null,
                        null,
                        List.of(),
                        List.of()));
    }

    @Test
    void 모델_effort_정형_출력_스키마를_보내고_응답_본문과_토큰_수를_돌려준다() {
        nextBody.set(message("end_turn", ScriptedLlmClient.VALID));

        LlmResponse response = client().complete(request());

        assertThat(response.text()).isEqualTo(ScriptedLlmClient.VALID);
        assertThat(response.stopReason()).isEqualTo(LlmResponse.StopReason.END_TURN);
        assertThat(response.inputTokens()).isEqualTo(1234);
        assertThat(response.outputTokens()).isEqualTo(567);

        JsonNode body = JSON.readTree(bodies.getFirst());
        assertThat(body.get("model").asString()).isEqualTo("claude-opus-5-5");
        assertThat(body.get("max_tokens").asInt()).isEqualTo(PromptParts.MAX_TOKENS);
        assertThat(body.get("output_config").get("effort").asString()).isEqualTo("low");
        JsonNode format = body.get("output_config").get("format");
        assertThat(format.get("type").asString()).isEqualTo("json_schema");
        assertThat(format.get("schema")).isEqualTo(JSON.readTree(AnalysisPrompt.JSON_SCHEMA));
        assertThat(body.get("system").toString()).contains("깃줍의 에디터");
        assertThat(body.get("messages").get(0).toString()).contains("octo/cat");
        assertThat(body.has("thinking")).isFalse();
        assertThat(body.has("fallbacks")).isFalse();
    }

    @Test
    void refusal과_max_tokens를_구분해_돌려준다() {
        nextBody.set(message("refusal", ""));
        assertThat(client().complete(request()).stopReason()).isEqualTo(LlmResponse.StopReason.REFUSAL);
        nextBody.set(message("max_tokens", "{\"hook\":"));
        assertThat(client().complete(request()).stopReason()).isEqualTo(LlmResponse.StopReason.MAX_TOKENS);
    }

    @Test
    void BE_106_거절이면_stop_details의_분류와_설명을_돌려주고_다른_응답이면_둘_다_null이다() {
        nextBody.set("""
                {"id":"msg_1","type":"message","role":"assistant","model":"claude-opus-5-5",
                 "content":[],
                 "stop_reason":"refusal","stop_sequence":null,
                 "stop_details":{"type":"refusal","category":"cyber","explanation":"사이버 보안 분류기"},
                 "usage":{"input_tokens":1234,"output_tokens":0}}""");

        LlmResponse refused = client().complete(request());

        assertThat(refused.stopReason()).isEqualTo(LlmResponse.StopReason.REFUSAL);
        assertThat(refused.refusalCategory()).isEqualTo("cyber");
        assertThat(refused.refusalExplanation()).isEqualTo("사이버 보안 분류기");
        assertThat(refused.text()).isEmpty();
        assertThat(refused.inputTokens()).isEqualTo(1234);

        nextBody.set("""
                {"id":"msg_1","type":"message","role":"assistant","model":"claude-opus-5-5",
                 "content":[],
                 "stop_reason":"refusal","stop_sequence":null,
                 "stop_details":{"type":"refusal","category":"cryptanalysis","explanation":null},
                 "usage":{"input_tokens":1,"output_tokens":0}}""");
        LlmResponse unknownCategory = client().complete(request());
        assertThat(unknownCategory.refusalCategory()).as("SDK가 모르는 분류도 글자 그대로").isEqualTo("cryptanalysis");
        assertThat(unknownCategory.refusalExplanation()).isNull();

        nextBody.set("""
                {"id":"msg_1","type":"message","role":"assistant","model":"claude-opus-5-5",
                 "content":[],
                 "stop_reason":"refusal","stop_sequence":null,
                 "stop_details":{"type":"refusal","category":null,"explanation":null},
                 "usage":{"input_tokens":1,"output_tokens":0}}""");
        assertThat(client().complete(request()).refusalCategory()).isNull();

        nextBody.set(message("end_turn", ScriptedLlmClient.VALID));
        LlmResponse normal = client().complete(request());
        assertThat(normal.refusalCategory()).isNull();
        assertThat(normal.refusalExplanation()).isNull();
    }

    @Test
    void BE_106_다시_요청은_모델만_다시_요청_모델이고_나머지_요청은_같으며_fallbacks를_보내지_않는다() {
        nextBody.set(message("end_turn", ScriptedLlmClient.VALID));

        client().complete(request());
        client().complete(request().toFallback());

        JsonNode main = JSON.readTree(bodies.get(0));
        JsonNode fallback = JSON.readTree(bodies.get(1));
        assertThat(main.get("model").asString()).isEqualTo("claude-opus-5-5");
        assertThat(fallback.get("model").asString()).isEqualTo("claude-opus-4-8");
        assertThat(((ObjectNode) fallback).put("model", "claude-opus-5-5"))
                .as("시스템·사용자 프롬프트·스키마·max_tokens·effort가 같다")
                .isEqualTo(main);
        assertThat(fallback.has("fallbacks")).isFalse();
        assertThat(fallback.has("thinking")).isFalse();
    }

    @Test
    void model_context_window_exceeded는_max_tokens와_같이_짧은_소개_대상으로_돌려준다() {
        nextBody.set(message("model_context_window_exceeded", "{\"hook\":"));
        assertThat(client().complete(request()).stopReason()).isEqualTo(LlmResponse.StopReason.MAX_TOKENS);
    }

    @Test
    void 서버_오류는_다시_요청하지_않고_LlmClientException이다() {
        nextStatus.set(529);
        nextBody.set("{\"type\":\"error\",\"error\":{\"type\":\"overloaded_error\",\"message\":\"Overloaded\"}}");

        assertThatThrownBy(() -> client().complete(request())).isInstanceOf(LlmClientException.class);
        assertThat(hits).hasValue(1);
    }

    @Test
    void 응답이_온_호출_실패는_예외_메시지에_HTTP_상태와_요청_ID를_넣는다() {
        nextStatus.set(529);
        nextRequestId.set("req_011CTestRequestId");
        nextBody.set("{\"type\":\"error\",\"error\":{\"type\":\"overloaded_error\",\"message\":\"Overloaded\"}}");

        assertThatThrownBy(() -> client().complete(request()))
                .isInstanceOf(LlmClientException.class)
                .hasMessageContaining("request-id req_011CTestRequestId")
                .hasMessageContaining("HTTP 529");
    }

    @Test
    void 요청_ID가_없는_응답이면_없음으로_적는다() {
        nextStatus.set(500);
        nextBody.set("{\"type\":\"error\",\"error\":{\"type\":\"api_error\",\"message\":\"boom\"}}");

        assertThatThrownBy(() -> client().complete(request()))
                .isInstanceOf(LlmClientException.class)
                .hasMessageContaining("request-id 없음");
    }

    @Test
    void 설정의_클라이언트는_재시도를_끈다() {
        nextStatus.set(500);
        nextBody.set("{\"type\":\"error\",\"error\":{\"type\":\"api_error\",\"message\":\"boom\"}}");
        AnthropicLlmClient configured = new AnthropicLlmClient(
                AnthropicOkHttpClient.builder()
                        .baseUrl("http://localhost:" + server.getAddress().getPort())
                        .apiKey("k")
                        .maxRetries(0)
                        .build(),
                "claude-opus-5-5",
                "claude-opus-4-8",
                "low");

        assertThatThrownBy(() -> configured.complete(request())).isInstanceOf(LlmClientException.class);
        assertThat(hits).hasValue(1);
    }

    @Test
    void ANTHROPIC_API_KEY가_비면_클라이언트를_만들지_않는다() {
        assertThatThrownBy(() -> AnthropicLlmClientConfiguration.requireApiKey(null))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("ANTHROPIC_API_KEY");
        assertThatThrownBy(() -> AnthropicLlmClientConfiguration.requireApiKey("  "))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("ANTHROPIC_API_KEY");
        assertThat(AnthropicLlmClientConfiguration.requireApiKey("k")).isEqualTo("k");
    }

    @Test
    void local_가짜는_스키마에_맞는_고정_응답을_토큰_0으로_돌려준다() {
        LlmResponse response = new LocalLlmClient().complete(request());

        assertThat(response.inputTokens()).isZero();
        assertThat(response.outputTokens()).isZero();
        assertThat(response.stopReason()).isEqualTo(LlmResponse.StopReason.END_TURN);
        JsonNode json = JSON.readTree(response.text());
        assertThat(json.propertyNames())
                .containsExactlyInAnyOrder("hook", "label", "oneLiner", "easyExplanation", "reason", "detail");
        assertThat(AnalysisOutput.parse(response.text())).isPresent();
    }

    @ParameterizedTest
    @ValueSource(strings = {ScriptedLlmClient.VALID, "{\"hook\":\"잘", ""})
    void BE_161_schema_enforcement_failed는_본문과_상관없이_SCHEMA_FAILED이고_본문과_토큰_수를_돌려준다(String text) {
        nextBody.set(message("schema_enforcement_failed", text));

        LlmResponse response = client().complete(request());

        assertThat(response.stopReason()).isEqualTo(LlmResponse.StopReason.SCHEMA_FAILED);
        assertThat(response.text()).isEqualTo(text);
        assertThat(response.inputTokens()).isEqualTo(1234);
        assertThat(response.outputTokens()).isEqualTo(567);
        assertThat(hits).hasValue(1);
    }

    @Test
    void BE_161_모르는_stop_reason은_그대로_OTHER다() {
        nextBody.set(message("something_new", ScriptedLlmClient.VALID));

        assertThat(client().complete(request()).stopReason()).isEqualTo(LlmResponse.StopReason.OTHER);
    }

    @Test
    void BE_161_요청의_모델과_effort는_설정값이고_설정을_주지_않으면_Opus_5_6과_high다() {
        nextBody.set(message("end_turn", ScriptedLlmClient.VALID));

        configured().complete(request());
        configured().complete(request().toFallback());
        configured("gitjoop.llm.model=claude-opus-5", "gitjoop.llm.effort=medium")
                .complete(request());

        assertModelAndEffort(bodies.get(0), "claude-opus-5-6", "high");
        assertModelAndEffort(bodies.get(1), "claude-opus-4-8", "high");
        assertModelAndEffort(bodies.get(2), "claude-opus-5", "medium");
    }

    LlmClient configured(String... settings) {
        AnthropicClient anthropic = AnthropicOkHttpClient.builder()
                .baseUrl("http://localhost:" + server.getAddress().getPort())
                .apiKey("test-anthropic-key")
                .maxRetries(0)
                .build();
        return new AnthropicLlmClientConfiguration().llmClient(anthropic, TestGitjoopProperties.bind(settings));
    }

    static void assertModelAndEffort(String requestBody, String model, String effort) {
        JsonNode body = JSON.readTree(requestBody);
        assertThat(body.get("model").asString()).isEqualTo(model);
        assertThat(body.get("output_config").get("effort").asString()).isEqualTo(effort);
    }
}
