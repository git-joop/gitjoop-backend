package com.gitjoop.mail.bounce;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.gitjoop.core.testsupport.TestGitjoopProperties;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.util.Base64;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

/** 수용 기준: 서명이 틀린 요청은 거절된다. local이 아닌 프로필에서 비밀값이 비면 빈이 만들어지지 않는다. */
class ResendWebhookVerifierTest {

    static final String SECRET = TestGitjoopProperties.RESEND_WEBHOOK_SECRET_VALUE;
    static final Instant NOW = Instant.parse("2026-11-30T00:00:00Z");
    static final String TS = String.valueOf(NOW.getEpochSecond());
    static final String ID = "msg_2abcDEF";
    static final String BODY = "{\"type\":\"email.bounced\",\"data\":{\"email_id\":\"e-1\"}}";

    private final Clock clock = Clock.fixed(NOW, ZoneId.of("Asia/Seoul"));
    private final ResendWebhookVerifier verifier = new ResendWebhookVerifier(SECRET, clock, true);

    /** Svix 문서 방식으로 직접 계산한 서명 (구현의 signatureFor와 독립). */
    static String svixSignature(String secret, String id, String ts, String body) throws Exception {
        byte[] key = Base64.getDecoder().decode(secret.substring("whsec_".length()));
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(key, "HmacSHA256"));
        return "v1,"
                + Base64.getEncoder()
                        .encodeToString(mac.doFinal((id + "." + ts + "." + body).getBytes(StandardCharsets.UTF_8)));
    }

    @Test
    void 맞는_서명은_통과한다() throws Exception {
        assertThat(verifier.verify(ID, TS, svixSignature(SECRET, ID, TS, BODY), BODY))
                .isTrue();
        assertThat(verifier.signatureFor(ID, TS, BODY)).isEqualTo(svixSignature(SECRET, ID, TS, BODY));
    }

    @Test
    void 여러_서명_중_하나만_맞아도_통과한다() throws Exception {
        String header = "v1,AAAAAAAA v1a,xyz " + svixSignature(SECRET, ID, TS, BODY);
        assertThat(verifier.verify(ID, TS, header, BODY)).isTrue();
    }

    @Test
    void 본문이나_ID나_시각이_바뀌면_거절한다() throws Exception {
        String sig = svixSignature(SECRET, ID, TS, BODY);
        assertThat(verifier.verify(ID, TS, sig, BODY.replace("e-1", "e-2"))).isFalse();
        assertThat(verifier.verify("msg_other", TS, sig, BODY)).isFalse();
        assertThat(verifier.verify(ID, String.valueOf(NOW.getEpochSecond() + 1), sig, BODY))
                .isFalse();
    }

    @Test
    void 다른_비밀값으로_서명하면_거절한다() throws Exception {
        String other = "whsec_"
                + Base64.getEncoder().encodeToString("another-secret-another-secret!".getBytes(StandardCharsets.UTF_8));
        assertThat(verifier.verify(ID, TS, svixSignature(other, ID, TS, BODY), BODY))
                .isFalse();
    }

    @Test
    void 시각이_5분_넘게_벗어나면_거절한다() throws Exception {
        String old = String.valueOf(NOW.minusSeconds(5 * 60 + 1).getEpochSecond());
        String future = String.valueOf(NOW.plusSeconds(5 * 60 + 1).getEpochSecond());
        String edge = String.valueOf(NOW.minusSeconds(5 * 60).getEpochSecond());
        assertThat(verifier.verify(ID, old, svixSignature(SECRET, ID, old, BODY), BODY))
                .isFalse();
        assertThat(verifier.verify(ID, future, svixSignature(SECRET, ID, future, BODY), BODY))
                .isFalse();
        assertThat(verifier.verify(ID, edge, svixSignature(SECRET, ID, edge, BODY), BODY))
                .isTrue();
    }

    @Test
    void 헤더가_없거나_형식이_틀리면_거절한다() throws Exception {
        String sig = svixSignature(SECRET, ID, TS, BODY);
        assertThat(verifier.verify(null, TS, sig, BODY)).isFalse();
        assertThat(verifier.verify(ID, null, sig, BODY)).isFalse();
        assertThat(verifier.verify(ID, TS, null, BODY)).isFalse();
        assertThat(verifier.verify(ID, TS, sig, null)).isFalse();
        assertThat(verifier.verify(ID, "not-a-number", sig, BODY)).isFalse();
        assertThat(verifier.verify(ID, TS, sig.substring(3), BODY)).isFalse(); // "v1," 없음
        assertThat(verifier.verify(ID, TS, "v1,%%%", BODY)).isFalse();
    }

    @Test
    void whsec_접두어가_없는_비밀값도_받는다() throws Exception {
        ResendWebhookVerifier bare = new ResendWebhookVerifier(SECRET.substring("whsec_".length()), clock, true);
        assertThat(bare.verify(ID, TS, svixSignature(SECRET, ID, TS, BODY), BODY))
                .isTrue();
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "   "})
    void 필수일_때_비밀값이_비면_만들어지지_않는다(String secret) {
        assertThatThrownBy(() -> new ResendWebhookVerifier(secret, clock, true))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("RESEND_WEBHOOK_SECRET");
    }

    @Test
    void 비밀값이_base64가_아니면_만들어지지_않고_메시지에_비밀값이_없다() {
        assertThatThrownBy(() -> new ResendWebhookVerifier("whsec_not*base64", clock, true))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("RESEND_WEBHOOK_SECRET")
                .hasMessageNotContaining("not*base64");
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "   "})
    void local에서_비밀값이_비면_모든_요청을_거절한다(String secret) throws Exception {
        ResendWebhookVerifier local = new ResendWebhookVerifier(secret, clock, false);
        assertThat(local.enabled()).isFalse();
        assertThat(local.verify(ID, TS, svixSignature(SECRET, ID, TS, BODY), BODY))
                .isFalse();
    }

    @Test
    void local에서도_비밀값이_있으면_검증한다() throws Exception {
        ResendWebhookVerifier local = new ResendWebhookVerifier(SECRET, clock, false);
        assertThat(local.verify(ID, TS, svixSignature(SECRET, ID, TS, BODY), BODY))
                .isTrue();
    }

    @Test
    void 서명은_시각_헤더_원문으로_계산한다() throws Exception {
        String raw = "0" + TS;

        assertThat(verifier.verify(ID, raw, svixSignature(SECRET, ID, raw, BODY), BODY))
                .as("BE-055: 헤더 원문으로 만든 서명은 통과")
                .isTrue();
        assertThat(verifier.verify(ID, raw, svixSignature(SECRET, ID, TS, BODY), BODY))
                .as("숫자로 다시 쓴 시각으로 만든 서명은 거절")
                .isFalse();
    }
}
