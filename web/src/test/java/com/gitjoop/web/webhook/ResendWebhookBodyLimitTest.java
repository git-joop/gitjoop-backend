package com.gitjoop.web.webhook;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import com.gitjoop.mail.bounce.BounceService;
import com.gitjoop.mail.bounce.ResendWebhookVerifier;
import com.gitjoop.mail.bounce.WebhookResult;
import jakarta.servlet.ReadListener;
import jakarta.servlet.ServletInputStream;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

/**
 * BE-115 수용 기준: 웹훅 본문은 64KB(65,536바이트)까지만 받는다(01-backend-setup.md §5.2 "본문 크기"). 서명은 실제
 * {@link ResendWebhookVerifier}로 만들고 확인하며, 본문은 읽은 바이트를 세는 스트림으로 보낸다. {@code processed_webhook_event}에
 * 쓰는 곳은 {@link BounceService}뿐이라, 부르지 않으면 행이 생기지 않는다.
 */
@ExtendWith(OutputCaptureExtension.class)
class ResendWebhookBodyLimitTest {

    private static final int LIMIT = 65_536;
    private static final String ID = "msg_1";
    private static final Instant NOW = Instant.parse("2026-12-25T00:00:00Z");
    private static final String TIMESTAMP = Long.toString(NOW.getEpochSecond());

    private final ResendWebhookVerifier verifier =
            new ResendWebhookVerifier("whsec_dGVzdC1zZWNyZXQ=", Clock.fixed(NOW, ZoneOffset.UTC), true);
    private final BounceService bounces = mock(BounceService.class);
    private final MockMvc mvc = MockMvcBuilders.standaloneSetup(new ResendWebhookController(verifier, bounces))
            .build();

    @Test
    void 한글이_든_본문도_서명이_맞으면_처리한다() throws Exception {
        String body = "{\"type\":\"email.bounced\",\"data\":{\"subject\":\"깃줍 오늘의 레포 🐹\"}}";
        given(bounces.handle(ID, body)).willReturn(WebhookResult.RECORDED);
        CountingRequest request = signed(body);

        assertThat(send(request)).isEqualTo(200);

        verify(bounces).handle(ID, body);
    }

    @Test
    void 정확히_65536바이트이고_서명이_맞으면_처리한다() throws Exception {
        String body = "가" + "a".repeat(LIMIT - 3);
        given(bounces.handle(ID, body)).willReturn(WebhookResult.RECORDED);
        CountingRequest request = signed(body);

        assertThat(request.declaredLength).isEqualTo(LIMIT);
        assertThat(send(request)).isEqualTo(200);

        verify(bounces).handle(ID, body);
    }

    @Test
    void 길이를_알리지_않아도_정확히_65536바이트이고_서명이_맞으면_처리한다() throws Exception {
        String body = "a".repeat(LIMIT);
        given(bounces.handle(ID, body)).willReturn(WebhookResult.RECORDED);

        assertThat(send(signed(body).withoutLength())).isEqualTo(200);

        verify(bounces).handle(ID, body);
    }

    @Test
    void 알린_길이가_65537이면_서명이_맞아도_본문을_읽지_않고_413이다(CapturedOutput output) throws Exception {
        CountingRequest request = signed("a".repeat(LIMIT + 1));

        assertThat(send(request)).isEqualTo(413);

        assertThat(request.opened).isFalse();
        assertThat(request.readBytes).isZero();
        verifyNoInteractions(bounces);
        assertOneWarning(output);
    }

    @ParameterizedTest
    @ValueSource(ints = {LIMIT + 1, 10 * LIMIT})
    void 길이를_알리지_않고_64KB보다_많이_보내면_서명이_맞아도_65537바이트까지만_읽고_413이다(int size, CapturedOutput output) throws Exception {
        CountingRequest request = signed("a".repeat(size)).withoutLength();

        assertThat(send(request)).isEqualTo(413);

        assertThat(request.readBytes).isEqualTo(LIMIT + 1);
        verifyNoInteractions(bounces);
        assertOneWarning(output);
    }

    @ParameterizedTest
    @ValueSource(strings = {"svix-id", "svix-timestamp", "svix-signature"})
    void 서명_헤더가_하나라도_없으면_본문을_읽지_않고_401이다(String missing) throws Exception {
        for (String body : new String[] {"{}", "a".repeat(LIMIT + 1)}) {
            CountingRequest request = signed(body);
            request.removeHeader(missing);

            assertThat(send(request)).isEqualTo(401);

            assertThat(request.opened).isFalse();
            assertThat(request.readBytes).isZero();
        }
        verifyNoInteractions(bounces);
    }

    @Test
    void 본문을_받다가_끊기면_400이고_처리하지_않는다() throws Exception {
        CountingRequest request = signed("{}");
        request.failure = new IOException("connection reset");

        assertThat(send(request)).isEqualTo(400);

        verifyNoInteractions(bounces);
    }

    private static void assertOneWarning(CapturedOutput output) {
        assertThat(output.getAll().lines().filter(line -> line.contains("ResendWebhookController")))
                .singleElement()
                .satisfies(line -> assertThat(line).contains("WARN", "65536바이트"));
    }

    private int send(CountingRequest request) throws Exception {
        return mvc.perform(servletContext -> request).andReturn().getResponse().getStatus();
    }

    private CountingRequest signed(String body) {
        CountingRequest request = new CountingRequest(body.getBytes(StandardCharsets.UTF_8));
        request.addHeader("svix-id", ID);
        request.addHeader("svix-timestamp", TIMESTAMP);
        request.addHeader("svix-signature", verifier.signatureFor(ID, TIMESTAMP, body));
        return request;
    }

    /** 본문을 얼마나 읽었는지 세는 요청. */
    private static final class CountingRequest extends MockHttpServletRequest {

        private final InputStream source;
        private long declaredLength;
        private boolean opened;
        private long readBytes;
        private IOException failure;

        CountingRequest(byte[] body) {
            super("POST", "/webhooks/resend");
            setContentType("application/json");
            this.source = new ByteArrayInputStream(body);
            this.declaredLength = body.length;
        }

        CountingRequest withoutLength() {
            declaredLength = -1;
            return this;
        }

        @Override
        public long getContentLengthLong() {
            return declaredLength;
        }

        @Override
        public int getContentLength() {
            return (int) declaredLength;
        }

        @Override
        public ServletInputStream getInputStream() {
            opened = true;
            return new ServletInputStream() {
                @Override
                public int read() throws IOException {
                    byte[] one = new byte[1];
                    return read(one, 0, 1) < 0 ? -1 : one[0] & 0xff;
                }

                @Override
                public int read(byte[] target, int offset, int length) throws IOException {
                    if (failure != null) {
                        throw failure;
                    }
                    int count = source.read(target, offset, length);
                    readBytes += Math.max(0, count);
                    return count;
                }

                @Override
                public boolean isFinished() {
                    return false;
                }

                @Override
                public boolean isReady() {
                    return true;
                }

                @Override
                public void setReadListener(ReadListener listener) {
                    throw new UnsupportedOperationException();
                }
            };
        }
    }
}
