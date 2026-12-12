package com.gitjoop.mail.alert;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.catchThrowable;
import static org.springframework.test.web.client.ExpectedCount.once;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withException;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import com.gitjoop.core.testsupport.TestGitjoopProperties;
import java.net.ConnectException;
import java.net.SocketTimeoutException;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.mock.http.client.MockClientHttpRequest;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.test.web.client.ResponseCreator;
import org.springframework.web.client.RestClient;

/**
 * BE-061 수용 기준: {@link DiscordOperatorAlertSender#checkConnection()}은 웹훅 주소로 본문 없는 {@code GET}을 1번 보내고
 * {@code POST}는 하지 않는다. 2xx면 성공, 404·500·연결 오류·타임아웃은 {@link OperatorAlertException}이고 메시지에 웹훅 주소·토큰이
 * 없다 (01-backend-setup.md §5.5 정한 것 4).
 */
class DiscordCheckConnectionTest {

    static final String WEBHOOK = TestGitjoopProperties.DISCORD_WEBHOOK_URL_VALUE;
    static final String TOKEN = WEBHOOK.substring(WEBHOOK.lastIndexOf('/') + 1);

    private final RestClient.Builder builder = RestClient.builder();
    private final MockRestServiceServer server =
            MockRestServiceServer.bindTo(builder).build();

    private DiscordOperatorAlertSender sender() {
        return new DiscordOperatorAlertSender(builder, WEBHOOK, "깃줍");
    }

    @Test
    void 웹훅_주소로_본문_없는_GET을_1번_보내고_200이면_성공한다() {
        AtomicReference<byte[]> body = new AtomicReference<>();
        server.expect(once(), requestTo(WEBHOOK))
                .andExpect(method(HttpMethod.GET))
                .andExpect(request -> body.set(((MockClientHttpRequest) request).getBodyAsBytes()))
                .andRespond(withSuccess("{\"id\":\"1\",\"token\":\"test\"}", MediaType.APPLICATION_JSON));

        assertThatCode(() -> sender().checkConnection()).doesNotThrowAnyException();

        server.verify();
        assertThat(body.get()).isEmpty();
    }

    @Test
    void 응답_404는_실패이고_메시지에_HTTP_상태만_있다() {
        OperatorAlertException e = failWith(withStatus(HttpStatus.NOT_FOUND));
        assertThat(e.reason()).isEqualTo("HTTP 404");
        assertThat(e.getMessage()).contains("HTTP 404");
    }

    @Test
    void 응답_429도_다시_요청하지_않고_실패다() {
        OperatorAlertException e = failWith(withStatus(HttpStatus.TOO_MANY_REQUESTS));
        assertThat(e.reason()).isEqualTo("HTTP 429");
    }

    @Test
    void 응답_500은_실패다() {
        OperatorAlertException e = failWith(withServerError());
        assertThat(e.reason()).isEqualTo("HTTP 500");
    }

    @Test
    void 연결_오류는_예외_클래스_이름_사슬로_실패한다() {
        OperatorAlertException e = failWith(withException(new ConnectException("Connection refused: " + WEBHOOK)));
        assertThat(e.reason()).contains("ConnectException");
    }

    @Test
    void 타임아웃은_실패다() {
        OperatorAlertException e = failWith(withException(new SocketTimeoutException("timeout " + WEBHOOK)));
        assertThat(e.reason()).contains("SocketTimeoutException");
    }

    private OperatorAlertException failWith(ResponseCreator response) {
        server.expect(once(), requestTo(WEBHOOK))
                .andExpect(method(HttpMethod.GET))
                .andRespond(response);

        Throwable thrown = catchThrowable(() -> sender().checkConnection());

        server.verify();
        assertThat(thrown).isInstanceOf(OperatorAlertException.class);
        OperatorAlertException e = (OperatorAlertException) thrown;
        assertThat(e.getMessage()).doesNotContain(WEBHOOK, "discord.test", "/webhooks/", TOKEN);
        assertThat(e.reason()).doesNotContain(WEBHOOK, "discord.test", "/webhooks/", TOKEN);
        return e;
    }
}
