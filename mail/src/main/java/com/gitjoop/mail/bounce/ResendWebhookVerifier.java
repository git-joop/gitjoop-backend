package com.gitjoop.mail.bounce;

import java.nio.charset.StandardCharsets;
import java.security.InvalidKeyException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.DateTimeException;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.jspecify.annotations.Nullable;

public class ResendWebhookVerifier {

    static final long TOLERANCE_MINUTES = 5;
    private static final Duration TOLERANCE = Duration.ofMinutes(TOLERANCE_MINUTES);
    private static final String SECRET_PREFIX = "whsec_";
    private static final String HMAC = "HmacSHA256";

    private final byte @Nullable [] key;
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
            throw new IllegalStateException(
                    "RESEND_WEBHOOK_SECRET(gitjoop.secrets.resend-webhook-secret)가 whsec_<base64> 형식이 아닙니다.");
        }
        if (key.length == 0) {
            throw new IllegalStateException("RESEND_WEBHOOK_SECRET(gitjoop.secrets.resend-webhook-secret)가 비어 있습니다.");
        }
    }

    public boolean enabled() {
        return key != null;
    }

    public boolean verify(String id, String timestamp, String signatureHeader, String body) {
        if (key == null || isBlank(id) || isBlank(timestamp) || isBlank(signatureHeader) || body == null) {
            return false;
        }
        Instant sentAt;
        try {
            sentAt = Instant.ofEpochSecond(Long.parseLong(timestamp.strip()));
        } catch (NumberFormatException | DateTimeException e) {
            return false;
        }
        Duration skew = Duration.between(sentAt, clock.instant()).abs();
        if (skew.compareTo(TOLERANCE) > 0) {
            return false;
        }
        byte[] expected = sign(id + "." + timestamp + "." + body);
        for (String part : signatureHeader.strip().split(" +", -1)) {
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
