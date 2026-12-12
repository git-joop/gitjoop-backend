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
            throw new IllegalStateException(
                    "DISCORD_WEBHOOK_URL(gitjoop.secrets.discord-webhook-url)이 비어 있습니다." + " local이 아닌 프로필에서는 필수입니다.");
        }
        if (!webhookUrl.startsWith("https://")) {
            throw new IllegalStateException(
                    "DISCORD_WEBHOOK_URL(gitjoop.secrets.discord-webhook-url)은 https://로 시작해야 합니다.");
        }
        URI uri;
        try {
            uri = URI.create(webhookUrl);
        } catch (IllegalArgumentException e) {
            throw new IllegalStateException("DISCORD_WEBHOOK_URL(gitjoop.secrets.discord-webhook-url)이 주소 형식이 아닙니다.");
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
            String reason = LogSafe.describe(e);
            throw new OperatorAlertException("디스코드 웹훅 요청이 실패했습니다: " + type + " (" + reason + ")", reason);
        }
        if (status == null || !status.is2xxSuccessful()) {
            String reason = "HTTP " + (status == null ? "?" : status.value());
            throw new OperatorAlertException("디스코드 웹훅 요청이 실패했습니다: " + type + " (" + reason + ")", reason);
        }
    }

    @Override
    public void checkConnection() {
        HttpStatusCode status;
        try {
            status = client.get().uri(webhook).exchange((request, response) -> response.getStatusCode(), true);
        } catch (RestClientException e) {
            String reason = LogSafe.describe(e);
            throw new OperatorAlertException("디스코드 웹훅 확인 요청이 실패했습니다 (" + reason + ")", reason);
        }
        if (status == null || !status.is2xxSuccessful()) {
            String reason = "HTTP " + (status == null ? "?" : status.value());
            throw new OperatorAlertException("디스코드 웹훅 확인 요청이 실패했습니다 (" + reason + ")", reason);
        }
    }

    public static ClientHttpRequestFactory requestFactory() {
        HttpClient httpClient =
                HttpClient.newBuilder().connectTimeout(CONNECT_TIMEOUT).build();
        JdkClientHttpRequestFactory factory = new JdkClientHttpRequestFactory(httpClient);
        factory.setReadTimeout(READ_TIMEOUT);
        return factory;
    }
}
