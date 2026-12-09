package com.gitjoop.mail.send;

import java.net.http.HttpClient;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Pattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.client.ClientHttpRequestFactory;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

/**
 * Resend HTTP API({@code POST /emails})로 보낸다 (01-backend-setup.md §5.2).
 * 다시 보내기는 하지 않는다. 요청이 실패하면 {@link MailSendException} (F-006).
 * {@code 429}(요청 수 초과)면 하위 타입 {@link MailRateLimitedException}을 던진다(§5.2 "429 구분").
 *
 * <p>Resend 오류 응답이면 HTTP 상태와 오류 본문의 {@code name} 칸만 warn 로그와 예외 메시지에 넣는다.
 * 본문의 {@code message} 칸과 받는 주소는 넣지 않는다(주소가 들어 있을 수 있음, §5.2 "오류 원인 로그").
 *
 * <p>만들어질 때 {@code RESEND_API_KEY}를 검증한다. 이 빈은 local이 아닌 프로필에서 앱 시작 때 만들어지므로,
 * 키가 비어 있으면 앱이 시작되지 않는다 (01-backend-setup.md §6.2).
 *
 * <p>호출 타임아웃은 연결 {@value #CONNECT_TIMEOUT_SECONDS}초, 응답 {@value #READ_TIMEOUT_SECONDS}초다
 * (02-architecture.md §5). 요청 팩토리는 {@link #requestFactory()}로 만들어 Resend 전용 빌더에만 넣는다
 * (다른 외부 호출의 설정에 영향을 주지 않게).
 */
public class ResendMailSender implements MailSender {

    static final int CONNECT_TIMEOUT_SECONDS = 5;
    static final int READ_TIMEOUT_SECONDS = 30;
    public static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(CONNECT_TIMEOUT_SECONDS);
    public static final Duration READ_TIMEOUT = Duration.ofSeconds(READ_TIMEOUT_SECONDS);

    private static final Logger log = LoggerFactory.getLogger(ResendMailSender.class);
    /** 오류 {@code name}으로 받아들이는 모양. 이 모양이 아니면(주소 등이 섞이면) 남기지 않는다. */
    private static final Pattern ERROR_NAME = Pattern.compile("[A-Za-z0-9_.-]{1,100}");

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
            // 메시지에 응답 본문(수신 주소가 담길 수 있음)을 넣지 않는다. 상태와 오류 name만 (02-architecture.md §4.3)
            String reason = describe(e);
            log.warn("Resend 오류 응답: {}", reason);
            String message = "Resend 발송 요청이 실패했습니다: " + reason;
            if (e.getStatusCode().value() == 429) {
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

    /** Resend 호출용 요청 팩토리: 연결 5초, 응답 30초 타임아웃. */
    public static ClientHttpRequestFactory requestFactory() {
        HttpClient httpClient =
                HttpClient.newBuilder().connectTimeout(CONNECT_TIMEOUT).build();
        JdkClientHttpRequestFactory factory = new JdkClientHttpRequestFactory(httpClient);
        factory.setReadTimeout(READ_TIMEOUT);
        return factory;
    }

    /** 예외 설명: HTTP 오류는 상태 코드와 오류 본문의 {@code name}(있으면)만, 그 밖에는 예외 종류만. */
    static String describe(RestClientException e) {
        if (e instanceof RestClientResponseException response) {
            String status = "HTTP " + response.getStatusCode().value();
            return errorName(response).map(name -> status + " " + name).orElse(status);
        }
        return e.getClass().getSimpleName();
    }

    /** 오류 본문 JSON의 {@code name} 칸. 본문이 JSON이 아니거나 칸이 없거나 모양이 이상하면 비어 있다. */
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

    /** {@code Retry-After}(초). 없거나 0 이상의 정수가 아니면 비어 있다(HTTP 날짜 형식은 읽지 않음). */
    static Optional<Duration> retryAfter(HttpHeaders headers) {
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

    /** Resend 응답 중 쓰는 값. */
    record ResendResponse(String id) {}

    /** Resend 오류 본문 중 쓰는 값. {@code message} 칸은 읽지 않는다(주소가 들어 있을 수 있음). */
    record ResendError(String name) {}
}
