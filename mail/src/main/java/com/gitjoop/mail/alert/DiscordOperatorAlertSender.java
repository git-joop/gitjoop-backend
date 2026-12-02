package com.gitjoop.mail.alert;

import com.gitjoop.core.log.LogSafe;
import com.gitjoop.core.port.OperatorAlertPort;
import com.gitjoop.core.view.AlertType;
import java.net.URI;
import java.net.http.HttpClient;
import java.time.Duration;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.http.client.ClientHttpRequestFactory;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

/**
 * 운영자 알림을 디스코드 웹훅으로 보낸다 (DEC-26, 01-backend-setup.md §5.4, BE-031).
 * {@code POST} JSON {@code {"content": …, "allowed_mentions": {"parse": []}}}(본문의 {@code @everyone} 등이 멘션되지 않게).
 * 2xx면 성공이다.
 *
 * <p>실패(2xx 아님·연결 오류·타임아웃)는 {@link OperatorAlertException}. 다시 보내지 않는다(429 포함).
 * <b>웹훅 주소는 비밀값</b>이라(주소 안에 토큰) 예외 메시지·로그에 넣지 않고 HTTP 상태나 예외 클래스 이름 사슬만 넣는다.
 *
 * <p>만들어질 때 주소를 검증한다: 비었거나 {@code https://}로 시작하지 않으면 {@link IllegalStateException}. 이 빈은 local이 아닌
 * 프로필에서 앱 시작 때 만들어지므로 결과적으로 앱이 뜨지 않는다 (01-backend-setup.md §6.2).
 *
 * <p>타임아웃은 연결 {@value #CONNECT_TIMEOUT_SECONDS}초, 응답 {@value #READ_TIMEOUT_SECONDS}초다.
 */
public class DiscordOperatorAlertSender implements OperatorAlertPort {

    static final int CONNECT_TIMEOUT_SECONDS = 5;
    static final int READ_TIMEOUT_SECONDS = 10;
    static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(CONNECT_TIMEOUT_SECONDS);
    static final Duration READ_TIMEOUT = Duration.ofSeconds(READ_TIMEOUT_SECONDS);

    private final RestClient client;
    private final URI webhook;
    private final String siteName;

    public DiscordOperatorAlertSender(RestClient.Builder builder, String webhookUrl, String siteName) {
        if (webhookUrl == null || webhookUrl.isBlank()) {
            throw new IllegalStateException("DISCORD_WEBHOOK_URL(gitjoop.secrets.discord-webhook-url)이 비어 있습니다."
                    + " local이 아닌 프로필에서는 필수입니다.");
        }
        if (!webhookUrl.startsWith("https://")) {
            // 값 자체는 비밀값이라 메시지에 넣지 않는다
            throw new IllegalStateException(
                    "DISCORD_WEBHOOK_URL(gitjoop.secrets.discord-webhook-url)은 https://로 시작해야 합니다.");
        }
        URI uri;
        try {
            uri = URI.create(webhookUrl);
        } catch (IllegalArgumentException e) {
            throw new IllegalStateException(
                    "DISCORD_WEBHOOK_URL(gitjoop.secrets.discord-webhook-url)이 주소 형식이 아닙니다.");
        }
        this.webhook = uri;
        this.client = builder.build();
        this.siteName = siteName;
    }

    @Override
    public void sendAlert(AlertType type, LocalDate date, String message) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("content", OperatorAlertContent.of(siteName, type, date, message));
        body.put("allowed_mentions", Map.of("parse", List.of()));
        HttpStatusCode status;
        try {
            status = client.post()
                    .uri(webhook)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(body)
                    .exchange((request, response) -> response.getStatusCode(), true);
        } catch (RestClientException e) {
            throw new OperatorAlertException("디스코드 웹훅 요청이 실패했습니다: " + type + " (" + LogSafe.describe(e) + ")");
        }
        if (status == null || !status.is2xxSuccessful()) {
            throw new OperatorAlertException("디스코드 웹훅 요청이 실패했습니다: " + type + " (HTTP "
                    + (status == null ? "?" : status.value()) + ")");
        }
    }

    /** 디스코드 호출용 요청 팩토리: 연결 5초, 응답 10초 타임아웃. */
    public static ClientHttpRequestFactory requestFactory() {
        HttpClient httpClient = HttpClient.newBuilder().connectTimeout(CONNECT_TIMEOUT).build();
        JdkClientHttpRequestFactory factory = new JdkClientHttpRequestFactory(httpClient);
        factory.setReadTimeout(READ_TIMEOUT);
        return factory;
    }
}
