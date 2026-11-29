package com.gitjoop.mail.send;

import java.net.http.HttpClient;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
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

    private final RestClient client;

    public ResendMailSender(RestClient.Builder builder, String apiKey, String baseUrl) {
        if (apiKey == null || apiKey.isBlank()) {
            throw new IllegalStateException(
                    "RESEND_API_KEY(gitjoop.secrets.resend-api-key)가 비어 있습니다. local이 아닌 프로필에서는 필수입니다.");
        }
        this.client = builder
                .baseUrl(baseUrl)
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
        } catch (RestClientException e) {
            // 메시지에 응답 본문(수신 주소가 담길 수 있음)을 넣지 않는다: 로그에 이메일을 남기지 않음 (02-architecture.md §4.3)
            throw new MailSendException("Resend 발송 요청이 실패했습니다: " + describe(e), e);
        }
        if (response == null || response.id() == null || response.id().isBlank()) {
            throw new MailSendException("Resend 응답에 메시지 ID가 없습니다.");
        }
        return new MailSendResult(response.id());
    }

    /** Resend 호출용 요청 팩토리: 연결 5초, 응답 30초 타임아웃. */
    public static ClientHttpRequestFactory requestFactory() {
        HttpClient httpClient = HttpClient.newBuilder().connectTimeout(CONNECT_TIMEOUT).build();
        JdkClientHttpRequestFactory factory = new JdkClientHttpRequestFactory(httpClient);
        factory.setReadTimeout(READ_TIMEOUT);
        return factory;
    }

    /** 예외 설명: HTTP 오류는 상태 코드만, 그 밖에는 예외 종류만. */
    static String describe(RestClientException e) {
        if (e instanceof RestClientResponseException response) {
            return "HTTP " + response.getStatusCode().value();
        }
        return e.getClass().getSimpleName();
    }

    /** Resend 응답 중 쓰는 값. */
    record ResendResponse(String id) {}
}
