package com.gitjoop.mail.bounce;

import java.nio.charset.StandardCharsets;
import java.security.InvalidKeyException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

/**
 * Resend 웹훅 서명 검증 (F-028, 01-backend-setup.md §5.2·§10). Resend는 Svix 방식으로 서명한다.
 *
 * <ul>
 *   <li>서명 대상: {@code svix-id + "." + svix-timestamp + "." + 요청 본문 원문}</li>
 *   <li>키: 비밀값 {@code whsec_<base64>}의 base64 부분을 디코딩한 바이트. HMAC-SHA256</li>
 *   <li>{@code svix-signature}: 공백으로 구분한 {@code v1,<base64 서명>} 목록. 하나라도 맞으면 통과</li>
 *   <li>{@code svix-timestamp}(초)가 주입된 {@link Clock}의 현재 시각에서 {@value #TOLERANCE_MINUTES}분 넘게 벗어나면 거절
 *       (재전송 공격 방지)</li>
 * </ul>
 *
 * <p>비밀값이 비어 있을 때: {@code required}이면(local이 아닌 프로필) 만들어질 때 예외를 던져 앱이 시작되지 않는다
 * (01-backend-setup.md §6.2). 아니면(local) 모든 요청을 거절한다.
 */
public class ResendWebhookVerifier {

    static final long TOLERANCE_MINUTES = 5;
    private static final Duration TOLERANCE = Duration.ofMinutes(TOLERANCE_MINUTES);
    private static final String SECRET_PREFIX = "whsec_";
    private static final String HMAC = "HmacSHA256";

    private final byte[] key;
    private final Clock clock;

    public ResendWebhookVerifier(String secret, Clock clock, boolean required) {
        this.clock = clock;
        if (secret == null || secret.isBlank()) {
            if (required) {
                throw new IllegalStateException("RESEND_WEBHOOK_SECRET(gitjoop.secrets.resend-webhook-secret)가 비어 있습니다."
                        + " local이 아닌 프로필에서는 필수입니다.");
            }
            this.key = null;
            return;
        }
        String encoded = secret.strip();
        if (encoded.startsWith(SECRET_PREFIX)) {
            encoded = encoded.substring(SECRET_PREFIX.length());
        }
        try {
            this.key = Base64.getDecoder().decode(encoded);
        } catch (IllegalArgumentException e) {
            // 메시지에 비밀값을 넣지 않는다
            throw new IllegalStateException(
                    "RESEND_WEBHOOK_SECRET(gitjoop.secrets.resend-webhook-secret)가 whsec_<base64> 형식이 아닙니다.");
        }
        if (key.length == 0) {
            throw new IllegalStateException("RESEND_WEBHOOK_SECRET(gitjoop.secrets.resend-webhook-secret)가 비어 있습니다.");
        }
    }

    /** 비밀값이 있어 서명을 검증할 수 있는가. 없으면(local) 모든 요청을 거절한다. */
    public boolean enabled() {
        return key != null;
    }

    /** 서명이 맞고 시각이 허용 범위 안이면 {@code true}. 헤더가 없거나 형식이 틀려도 {@code false}. */
    public boolean verify(String id, String timestamp, String signatureHeader, String body) {
        if (key == null || isBlank(id) || isBlank(timestamp) || isBlank(signatureHeader) || body == null) {
            return false;
        }
        Instant sentAt;
        try {
            sentAt = Instant.ofEpochSecond(Long.parseLong(timestamp.strip()));
        } catch (NumberFormatException | java.time.DateTimeException e) {
            return false;
        }
        Duration skew = Duration.between(sentAt, clock.instant()).abs();
        if (skew.compareTo(TOLERANCE) > 0) {
            return false;
        }
        byte[] expected = sign(id + "." + timestamp + "." + body); // Svix는 헤더 원문으로 서명한다
        for (String part : signatureHeader.strip().split(" +")) {
            int comma = part.indexOf(',');
            if (comma < 0 || !part.substring(0, comma).equals("v1")) {
                continue;
            }
            byte[] given;
            try {
                given = Base64.getDecoder().decode(part.substring(comma + 1));
            } catch (IllegalArgumentException e) {
                continue;
            }
            if (MessageDigest.isEqual(expected, given)) {
                return true;
            }
        }
        return false;
    }

    /** {@code v1,<base64>} 서명 하나를 만든다. 테스트에서 서명한 가짜 웹훅을 만들 때도 쓴다. */
    public String signatureFor(String id, String timestamp, String body) {
        if (key == null) {
            throw new IllegalStateException("비밀값이 없어 서명할 수 없습니다.");
        }
        return "v1," + Base64.getEncoder().encodeToString(sign(id + "." + timestamp + "." + body));
    }

    private byte[] sign(String content) {
        try {
            Mac mac = Mac.getInstance(HMAC);
            mac.init(new SecretKeySpec(key, HMAC));
            return mac.doFinal(content.getBytes(StandardCharsets.UTF_8));
        } catch (NoSuchAlgorithmException | InvalidKeyException e) {
            throw new IllegalStateException(e);
        }
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }
}
