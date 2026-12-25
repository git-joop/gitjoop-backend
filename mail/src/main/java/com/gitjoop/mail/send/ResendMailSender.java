package com.gitjoop.mail.send;

import com.gitjoop.core.delivery.SendQuota;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Pattern;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.client.ClientHttpRequestFactory;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

public class ResendMailSender implements MailSender {

    static final int CONNECT_TIMEOUT_SECONDS = 5;
    static final int READ_TIMEOUT_SECONDS = 30;
    public static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(CONNECT_TIMEOUT_SECONDS);
    public static final Duration READ_TIMEOUT = Duration.ofSeconds(READ_TIMEOUT_SECONDS);

    private static final Logger log = LoggerFactory.getLogger(ResendMailSender.class);
    private static final Pattern ERROR_NAME = Pattern.compile("[A-Za-z0-9_.-]{1,100}");
    private static final Map<String, SendQuota> QUOTA_ERRORS =
            Map.of("daily_quota_exceeded", SendQuota.DAILY, "monthly_quota_exceeded", SendQuota.MONTHLY);

    private final RestClient client;

    public ResendMailSender(RestClient.Builder builder, String apiKey, String baseUrl) {
        if (apiKey == null || apiKey.isBlank()) {
            throw new IllegalStateException(
                    "RESEND_API_KEY(gitjoop.secrets.resend-api-key)가 비어 있습니다. local이 아닌 프로필에서는 필수입니다.");
        }
        this.client = builder.baseUrl(baseUrl)
                .defaultHeader(HttpHeaders.AUTHORIZATION, "Bearer " + apiKey)
                .build();
    }

    @Override
    public MailSendResult send(OutgoingMail mail) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("from", mail.from());
        body.put("to", List.of(mail.to()));
        body.put("subject", mail.subject());
        if (mail.html() != null) {
            body.put("html", mail.html());
        }
        body.put("text", mail.text());
        if (!mail.headers().isEmpty()) {
            body.put("headers", mail.headers());
        }
        ResendResponse response;
        try {
            response = client.post()
                    .uri("/emails")
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(body)
                    .retrieve()
                    .body(ResendResponse.class);
        } catch (RestClientResponseException e) {
            String reason = describe(e);
            log.warn("Resend 오류 응답: {}", reason);
            String message = "Resend 발송 요청이 실패했습니다: " + reason;
            if (e.getStatusCode().value() == 429) {
                SendQuota quota = errorName(e).map(QUOTA_ERRORS::get).orElse(null);
                if (quota != null) {
                    throw new MailQuotaExceededException(message, quota, e);
                }
                throw new MailRateLimitedException(
                        message, retryAfter(e.getResponseHeaders()).orElse(null), e);
            }
            throw new MailSendException(message, e);
        } catch (RestClientException e) {
            throw new MailSendException("Resend 발송 요청이 실패했습니다: " + describe(e), e);
        }
        if (response == null || response.id() == null || response.id().isBlank()) {
            throw new MailSendException("Resend 응답에 메시지 ID가 없습니다.");
        }
        return new MailSendResult(response.id());
    }

    public static ClientHttpRequestFactory requestFactory() {
        return HttpRequestFactories.create(CONNECT_TIMEOUT, READ_TIMEOUT);
    }

    static String describe(RestClientException e) {
        if (e instanceof RestClientResponseException response) {
            String status = "HTTP " + response.getStatusCode().value();
            return errorName(response).map(name -> status + " " + name).orElse(status);
        }
        return e.getClass().getSimpleName();
    }

    static Optional<String> errorName(RestClientResponseException e) {
        try {
            ResendError error = e.getResponseBodyAs(ResendError.class);
            if (error == null
                    || error.name() == null
                    || !ERROR_NAME.matcher(error.name()).matches()) {
                return Optional.empty();
            }
            return Optional.of(error.name());
        } catch (RuntimeException notJson) {
            return Optional.empty();
        }
    }

    static Optional<Duration> retryAfter(@Nullable HttpHeaders headers) {
        String value = headers == null ? null : headers.getFirst(HttpHeaders.RETRY_AFTER);
        if (value == null) {
            return Optional.empty();
        }
        try {
            long seconds = Long.parseLong(value.trim());
            return seconds < 0 ? Optional.empty() : Optional.of(Duration.ofSeconds(seconds));
        } catch (NumberFormatException e) {
            return Optional.empty();
        }
    }

    record ResendResponse(String id) {}

    record ResendError(String name) {}
}
