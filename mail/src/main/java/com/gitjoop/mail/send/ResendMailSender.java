package com.gitjoop.mail.send;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

/**
 * Resend HTTP API({@code POST /emails})로 보낸다 (01-backend-setup.md §5.2).
 * 다시 보내기는 하지 않는다. 요청이 실패하면 {@link MailSendException} (F-006).
 *
 * <p>만들어질 때 {@code RESEND_API_KEY}를 검증한다. 이 빈은 local이 아닌 프로필에서 앱 시작 때 만들어지므로,
 * 키가 비어 있으면 앱이 시작되지 않는다 (01-backend-setup.md §6.2).
 */
public class ResendMailSender implements MailSender {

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
            throw new MailSendException("Resend 발송 요청이 실패했습니다: " + e.getMessage(), e);
        }
        if (response == null || response.id() == null || response.id().isBlank()) {
            throw new MailSendException("Resend 응답에 메시지 ID가 없습니다.");
        }
        return new MailSendResult(response.id());
    }

    /** Resend 응답 중 쓰는 값. */
    record ResendResponse(String id) {}
}
