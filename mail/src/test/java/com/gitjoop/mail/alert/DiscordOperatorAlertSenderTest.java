package com.gitjoop.mail.alert;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.catchThrowable;
import static org.springframework.test.web.client.ExpectedCount.once;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.jsonPath;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withException;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withTooManyRequests;

import com.gitjoop.core.testsupport.TestGitjoopProperties;
import com.gitjoop.core.view.AlertType;
import java.net.ConnectException;
import java.net.SocketTimeoutException;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.mock.http.client.MockClientHttpRequest;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * BE-031 수용 기준: 디스코드 웹훅 요청 모양({@code content} 첫 줄, {@code allowed_mentions}, 2,000자 자르기)과 실패 처리
 * (예외·로그에 웹훅 주소 없음, 다시 요청하지 않음), 시작 시 주소 검증.
 */
@ExtendWith(OutputCaptureExtension.class)
class DiscordOperatorAlertSenderTest {

    static final String WEBHOOK = TestGitjoopProperties.DISCORD_WEBHOOK_URL_VALUE;
    static final String SECRET_HOST = "discord.test";
    static final LocalDate DEC_2 = LocalDate.of(2026, 12, 2);
    static final Logger callerLog = LoggerFactory.getLogger("test.caller");

    private final RestClient.Builder builder = RestClient.builder();
    private final MockRestServiceServer server =
            MockRestServiceServer.bindTo(builder).build();
    private final JsonMapper json = JsonMapper.builder().build();

    private DiscordOperatorAlertSender sender() {
        return new DiscordOperatorAlertSender(builder, WEBHOOK, "깃줍");
    }

    @Test
    void content_첫_줄은_사이트_이름_운영_알림_종류_날짜이고_멘션을_막는다() {
        AtomicReference<String> body = new AtomicReference<>();
        server.expect(once(), requestTo(WEBHOOK))
                .andExpect(method(HttpMethod.POST))
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.allowed_mentions.parse").isArray())
                .andExpect(jsonPath("$.allowed_mentions.parse").isEmpty())
                .andExpect(
                        request -> body.set(((MockClientHttpRequest) request).getBodyAsString(StandardCharsets.UTF_8)))
                .andRespond(withStatus(HttpStatus.NO_CONTENT));

        sender().sendAlert(AlertType.COLLECT_FAILED, DEC_2, "Trending 수집에 실패했습니다. @everyone");

        server.verify();
        JsonNode node = json.readTree(body.get());
        assertThat(node.get("content").asString()).isEqualTo("[깃줍 운영] 수집 실패 12/2\n\nTrending 수집에 실패했습니다. @everyone");
        assertThat(node.get("content").asString().lines().findFirst()).hasValue("[깃줍 운영] 수집 실패 12/2");
        assertThat(node.get("allowed_mentions").get("parse").size()).isZero();
    }

    @Test
    void 내용이_2000자를_넘으면_content는_2000자이고_말줄임표로_끝난다() {
        AtomicReference<String> body = new AtomicReference<>();
        server.expect(once(), requestTo(WEBHOOK))
                .andExpect(
                        request -> body.set(((MockClientHttpRequest) request).getBodyAsString(StandardCharsets.UTF_8)))
                .andRespond(withStatus(HttpStatus.NO_CONTENT));

        sender().sendAlert(AlertType.STEP_FAILED, DEC_2, "가".repeat(3_000));

        String content = json.readTree(body.get()).get("content").asString();
        assertThat(content).hasSize(2_000).endsWith("…").startsWith("[깃줍 운영] 단계 실패 12/2\n\n가");
    }

    @Test
    void 내용이_2000자_이하면_자르지_않는다() {
        String exact = OperatorAlertContent.of("깃줍", AlertType.ALL_SHORT, DEC_2, "");
        String message = "나".repeat(OperatorAlertContent.MAX_LENGTH - exact.length());
        assertThat(OperatorAlertContent.of("깃줍", AlertType.ALL_SHORT, DEC_2, message))
                .hasSize(2_000)
                .doesNotContain("…");
    }

    @Test
    void 웹훅이_500이면_예외이고_예외와_로그에_주소가_없고_다시_요청하지_않는다(CapturedOutput output) {
        server.expect(once(), requestTo(WEBHOOK)).andRespond(withServerError());

        Throwable thrown = catchThrowable(() -> sender().sendAlert(AlertType.SEND_MISSED, DEC_2, "내용"));
        callerLog.error("운영자 알림을 보내지 못함", thrown); // 부르는 쪽처럼 스택과 함께 남겨 본다

        server.verify(); // 요청 1번
        assertThat(thrown)
                .isInstanceOf(OperatorAlertException.class)
                .hasMessageContaining("HTTP 500")
                .hasNoCause();
        assertThat(thrown.getMessage()).doesNotContain(SECRET_HOST);
        assertThat(output.getAll()).contains("HTTP 500").doesNotContain(SECRET_HOST);
    }

    @Test
    void 연결에_실패하면_예외이고_예외와_로그에_주소가_없다(CapturedOutput output) {
        server.expect(once(), requestTo(WEBHOOK))
                .andRespond(withException(new ConnectException("Connection refused: " + WEBHOOK)));

        Throwable thrown = catchThrowable(() -> sender().sendAlert(AlertType.COLLECT_MISSED, DEC_2, "내용"));
        callerLog.error("운영자 알림을 보내지 못함", thrown);

        server.verify();
        assertThat(thrown)
                .isInstanceOf(OperatorAlertException.class)
                .hasNoCause()
                .hasMessageContaining("ResourceAccessException ← ConnectException");
        assertThat(thrown.getMessage()).doesNotContain(SECRET_HOST);
        assertThat(output.getAll()).doesNotContain(SECRET_HOST);
    }

    @Test
    void 타임아웃도_예외이고_주소가_없다() {
        server.expect(once(), requestTo(WEBHOOK))
                .andRespond(withException(new SocketTimeoutException("Read timed out")));

        assertThatThrownBy(() -> sender().sendAlert(AlertType.SEND_INTERRUPTED, DEC_2, "내용"))
                .isInstanceOf(OperatorAlertException.class)
                .hasMessageContaining("SocketTimeoutException")
                .hasMessageNotContaining(SECRET_HOST);
        server.verify();
    }

    @Test
    void 웹훅이_429여도_다시_요청하지_않는다() {
        server.expect(once(), requestTo(WEBHOOK)).andRespond(withTooManyRequests());

        assertThatThrownBy(() -> sender().sendAlert(AlertType.AI_COST_LIMIT, DEC_2, "내용"))
                .isInstanceOf(OperatorAlertException.class)
                .hasMessageContaining("HTTP 429");
        server.verify();
    }

    @Test
    void 웹훅_주소가_비었거나_https가_아니면_만들어지지_않고_메시지에_값이_없다() {
        for (String bad : new String[] {null, "", "  "}) {
            assertThatThrownBy(() -> new DiscordOperatorAlertSender(builder, bad, "깃줍"))
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessageContaining("DISCORD_WEBHOOK_URL");
        }
        assertThatThrownBy(() -> new DiscordOperatorAlertSender(builder, "http://discord.test/api/webhooks/1/x", "깃줍"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("https://")
                .hasMessageNotContaining(SECRET_HOST);
        assertThatCode(() -> new DiscordOperatorAlertSender(builder, WEBHOOK, "깃줍"))
                .doesNotThrowAnyException();
    }

    @Test
    void 타임아웃은_연결_5초_응답_10초다() {
        assertThat(DiscordOperatorAlertSender.CONNECT_TIMEOUT).hasSeconds(5);
        assertThat(DiscordOperatorAlertSender.READ_TIMEOUT).hasSeconds(10);
    }

    /** BE-061: 배치 시작 때의 디스코드 확인은 웹훅 주소에 본문 없는 GET 1번이다 (01-backend-setup.md §5.5 "정한 것 4"). */
    @Test
    void checkConnection은_웹훅_주소로_본문_없는_GET을_1번_보내고_200이면_성공이다() {
        server.expect(once(), requestTo(WEBHOOK))
                .andExpect(method(HttpMethod.GET))
                .andExpect(request -> assertThat(((MockClientHttpRequest) request).getBodyAsBytes())
                        .isEmpty())
                .andRespond(withStatus(HttpStatus.OK)
                        .contentType(MediaType.APPLICATION_JSON)
                        .body("{\"id\":\"1\",\"token\":\"test\"}"));

        assertThatCode(() -> sender().checkConnection()).doesNotThrowAnyException();
        server.verify(); // GET 1번, POST 0번
    }

    @Test
    void checkConnection이_404_500_429면_예외이고_메시지에_웹훅_주소와_토큰이_없고_다시_요청하지_않는다(CapturedOutput output) {
        for (HttpStatus status :
                new HttpStatus[] {HttpStatus.NOT_FOUND, HttpStatus.INTERNAL_SERVER_ERROR, HttpStatus.TOO_MANY_REQUESTS
                }) {
            server.reset();
            server.expect(once(), requestTo(WEBHOOK))
                    .andExpect(method(HttpMethod.GET))
                    .andRespond(withStatus(status));

            Throwable thrown = catchThrowable(() -> sender().checkConnection());
            callerLog.error("디스코드 연결 확인 실패", thrown);

            server.verify();
            assertThat(thrown)
                    .as(status.toString())
                    .isInstanceOf(OperatorAlertException.class)
                    .hasNoCause()
                    .hasMessageContaining("HTTP " + status.value());
            assertThat(((OperatorAlertException) thrown).reason()).isEqualTo("HTTP " + status.value());
            assertThat(thrown.getMessage()).doesNotContain(SECRET_HOST).doesNotContain("/test");
        }
        assertThat(output.getAll()).doesNotContain(SECRET_HOST).doesNotContain("webhooks/1/test");
    }

    @Test
    void checkConnection이_연결_오류나_타임아웃이면_예외이고_메시지에_웹훅_주소와_토큰이_없다(CapturedOutput output) {
        server.expect(once(), requestTo(WEBHOOK))
                .andExpect(method(HttpMethod.GET))
                .andRespond(withException(new ConnectException("Connection refused: " + WEBHOOK)));

        Throwable thrown = catchThrowable(() -> sender().checkConnection());
        callerLog.error("디스코드 연결 확인 실패", thrown);

        server.verify();
        assertThat(thrown)
                .isInstanceOf(OperatorAlertException.class)
                .hasNoCause()
                .hasMessageContaining("ResourceAccessException ← ConnectException");
        assertThat(((OperatorAlertException) thrown).reason()).isEqualTo("ResourceAccessException ← ConnectException");
        assertThat(thrown.getMessage()).doesNotContain(SECRET_HOST).doesNotContain("webhooks/1/test");
        assertThat(output.getAll()).doesNotContain(SECRET_HOST);

        server.reset();
        server.expect(once(), requestTo(WEBHOOK))
                .andExpect(method(HttpMethod.GET))
                .andRespond(withException(new SocketTimeoutException("Read timed out")));
        assertThatThrownBy(() -> sender().checkConnection())
                .isInstanceOf(OperatorAlertException.class)
                .hasMessageContaining("SocketTimeoutException")
                .hasMessageNotContaining(SECRET_HOST);
        server.verify();
    }
}
