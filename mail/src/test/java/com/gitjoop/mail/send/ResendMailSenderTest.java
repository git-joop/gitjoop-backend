package com.gitjoop.mail.send;

import static com.gitjoop.mail.support.MailTestSupport.BASE_URL;
import static com.gitjoop.mail.support.MailTestSupport.FROM;
import static com.gitjoop.mail.support.MailTestSupport.OPERATOR;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.startsWith;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.jsonPath;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import com.gitjoop.core.delivery.SendQuota;
import com.gitjoop.core.sample.DigestSamples;
import com.gitjoop.core.subscription.SubscriberRepository;
import com.gitjoop.core.view.DigestView;
import com.gitjoop.mail.render.MailContentRenderer;
import com.gitjoop.mail.render.RenderedMail;
import com.gitjoop.mail.support.MailTestSupport;
import java.io.IOException;
import java.time.Duration;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

/**
 * 수용 기준(MockRestServiceServer):
 * 정기 메일 요청에 HTML·텍스트 본문, 제목(digest.subject), List-Unsubscribe, List-Unsubscribe-Post가 들어간다.
 * 운영자 알림·인증 메일이 설정의 운영자 주소·보내는 주소로 나간다. 템플릿은 실제 파일(FE-004)을 쓴다.
 */
@ExtendWith(OutputCaptureExtension.class)
class ResendMailSenderTest {

    private static final String RESEND = "https://api.resend.test";
    private static final String KEY = "re_test_key";
    private static final String OK = "{\"id\":\"msg-1\"}";

    private final MailContentRenderer contents = MailTestSupport.contents();
    private final DigestView digest = new DigestSamples(BASE_URL).digestFull();
    private MockRestServiceServer server;
    private ResendMailSender sender;
    private DailyMailService daily;

    @BeforeEach
    void setUp() {
        RestClient.Builder builder = RestClient.builder();
        server = MockRestServiceServer.bindTo(builder).build();
        sender = new ResendMailSender(builder, KEY, RESEND);
        SubscriberRepository subscribers = mock(SubscriberRepository.class);
        when(subscribers.findByUnsubscribeToken(anyString())).thenReturn(Optional.empty());
        daily = new DailyMailService(contents, sender, MailTestSupport.properties(), subscribers);
    }

    @Test
    void 매일_메일_요청에_본문_제목_수신_거부_헤더가_들어간다() {
        RenderedMail expected = contents.daily(digest, BASE_URL + "/unsubscribe?token=tok-123");
        assertThat(expected.html()).isNotBlank();
        assertThat(expected.text()).isNotBlank();

        server.expect(requestTo(RESEND + "/emails"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header(HttpHeaders.AUTHORIZATION, "Bearer " + KEY))
                .andExpect(jsonPath("$.from").value(FROM))
                .andExpect(jsonPath("$.to[0]").value("reader@example.com"))
                .andExpect(jsonPath("$.subject").value(digest.subject()))
                .andExpect(jsonPath("$.html").value(expected.html()))
                .andExpect(jsonPath("$.text").value(expected.text()))
                .andExpect(jsonPath("$.headers['List-Unsubscribe']")
                        .value("<" + BASE_URL + "/unsubscribe/one-click?token=tok-123>"))
                .andExpect(jsonPath("$.headers['List-Unsubscribe-Post']").value("List-Unsubscribe=One-Click"))
                .andRespond(withSuccess(OK, MediaType.APPLICATION_JSON));

        MailSendResult result = daily.sendToSubscriber(digest, "reader@example.com", "tok-123");

        assertThat(result.messageId()).isEqualTo("msg-1");
        server.verify();
    }

    @Test
    void 미리보기_메일은_운영자_주소로_가고_미리보기_토큰을_쓴다() {
        DigestView preview = new DigestSamples(BASE_URL).digestPreview();
        server.expect(requestTo(RESEND + "/emails"))
                .andExpect(jsonPath("$.to[0]").value(OPERATOR))
                .andExpect(jsonPath("$.subject").value(preview.subject()))
                .andExpect(jsonPath("$.headers['List-Unsubscribe']")
                        .value(startsWith("<" + BASE_URL + "/unsubscribe/one-click?token=preview-")))
                .andExpect(jsonPath("$.headers['List-Unsubscribe-Post']").value("List-Unsubscribe=One-Click"))
                .andRespond(withSuccess(OK, MediaType.APPLICATION_JSON));

        daily.sendPreview(preview);

        server.verify();
    }

    @Test
    void 인증_메일은_신청한_주소로_보내는_주소에서_나간다() {
        server.expect(requestTo(RESEND + "/emails"))
                .andExpect(jsonPath("$.from").value(FROM))
                .andExpect(jsonPath("$.to[0]").value("new@example.com"))
                .andExpect(jsonPath("$.subject").value("[깃줍] 구독 인증을 완료해 주세요"))
                .andExpect(jsonPath("$.html").isNotEmpty())
                .andExpect(jsonPath("$.text").isNotEmpty())
                .andRespond(withSuccess(OK, MediaType.APPLICATION_JSON));

        new VerificationMailSender(contents, sender, MailTestSupport.properties())
                .sendVerificationMail("new@example.com", BASE_URL + "/subscribe/verify?token=v-1");

        server.verify();
    }

    @Test
    void 이름에_큰따옴표와_괄호가_있는_보내는_주소도_글자_그대로_from에_들어간다() {
        String from = "\"줍더지 (깃줍)\" <noreply@gitjoop.com>";
        server.expect(requestTo(RESEND + "/emails"))
                .andExpect(jsonPath("$.from").value(from))
                .andExpect(content().string(containsString("\"from\":\"\\\"줍더지 (깃줍)\\\" <noreply@gitjoop.com>\"")))
                .andRespond(withSuccess(OK, MediaType.APPLICATION_JSON));

        sender.send(new OutgoingMail(from, "reader@example.com", "s", null, "t", null));

        server.verify();
    }

    @Test
    void Resend가_실패하면_다시_요청하지_않고_예외를_던진다() {
        server.expect(requestTo(RESEND + "/emails")).andRespond(withServerError());

        assertThatThrownBy(() -> daily.sendToSubscriber(digest, "reader@example.com", "tok-123"))
                .isInstanceOf(MailSendException.class);
        server.verify(); // 요청은 1번뿐
    }

    @Test
    void 응답에_메시지_ID가_없으면_실패다() {
        server.expect(requestTo(RESEND + "/emails")).andRespond(withSuccess("{}", MediaType.APPLICATION_JSON));

        assertThatThrownBy(() -> daily.sendToSubscriber(digest, "reader@example.com", "tok-123"))
                .isInstanceOf(MailSendException.class);
    }

    @Test
    void 실패_메시지에는_응답_본문을_넣지_않는다() {
        server.expect(requestTo(RESEND + "/emails"))
                .andRespond(withStatus(HttpStatus.UNPROCESSABLE_CONTENT)
                        .contentType(MediaType.APPLICATION_JSON)
                        .body("{\"message\":\"Invalid `to` field: reader@example.com\"}"));

        assertThatThrownBy(() -> sender.send(new OutgoingMail(FROM, "reader@example.com", "s", null, "t", null)))
                .isInstanceOf(MailSendException.class)
                .hasMessageContaining("HTTP 422")
                .hasMessageNotContaining("reader@example.com");
    }

    // ── BE-020: 429 구분, 오류 이름 로그 ──────────────────────────────────────

    private OutgoingMail plainMail() {
        return new OutgoingMail(FROM, "someone@example.com", "s", null, "t", null);
    }

    @Test
    void 응답이_429이고_Retry_After가_3이면_MailRateLimitedException이고_retryAfter가_3초다() {
        server.expect(requestTo(RESEND + "/emails"))
                .andRespond(withStatus(HttpStatus.TOO_MANY_REQUESTS)
                        .header(HttpHeaders.RETRY_AFTER, "3")
                        .contentType(MediaType.APPLICATION_JSON)
                        .body("{\"name\":\"rate_limit_exceeded\",\"message\":\"Too many requests\"}"));

        assertThatThrownBy(() -> sender.send(plainMail()))
                .isInstanceOfSatisfying(MailRateLimitedException.class, e -> {
                    assertThat(e.retryAfter()).contains(Duration.ofSeconds(3));
                    assertThat(e.getMessage()).contains("429").contains("rate_limit_exceeded");
                })
                .isInstanceOf(MailSendException.class);
        server.verify(); // 다시 요청하지 않는다
    }

    // ── BE-114: 하루·한 달 발송 한도 ─────────────────────────────────────────

    @ParameterizedTest
    @CsvSource({"daily_quota_exceeded, DAILY", "monthly_quota_exceeded, MONTHLY"})
    void 응답이_429이고_한도_초과_이름이면_MailQuotaExceededException이고_다시_요청하지_않는다(
            String name, SendQuota quota, CapturedOutput output) {
        server.expect(requestTo(RESEND + "/emails"))
                .andRespond(withStatus(HttpStatus.TOO_MANY_REQUESTS)
                        .header(HttpHeaders.RETRY_AFTER, "3")
                        .contentType(MediaType.APPLICATION_JSON)
                        .body("{\"statusCode\":429,\"name\":\"" + name
                                + "\",\"message\":\"quota of someone@example.com\"}"));

        assertThatThrownBy(() -> daily.sendToSubscriber(digest, "someone@example.com", "tok-123"))
                .isInstanceOfSatisfying(
                        MailQuotaExceededException.class,
                        e -> assertThat(e.quota()).isEqualTo(quota))
                .isInstanceOf(MailSendException.class)
                .isNotInstanceOf(MailRateLimitedException.class)
                .hasMessageEndingWith("HTTP 429 " + name);
        server.verify();
        assertThat(output.getAll()).contains(name).doesNotContain("someone@example.com");
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "{\"name\":\"run_quota_exceeded\"}",
                "{\"name\":\"daily_search_quota_exceeded\"}",
                "{\"message\":\"daily_quota_exceeded\"}",
                "{}",
                "",
                "<html>daily_quota_exceeded</html>"
            })
    void 응답이_429인데_모르는_이름이거나_이름을_읽지_못하면_MailRateLimitedException이다(String body) {
        server.expect(requestTo(RESEND + "/emails"))
                .andRespond(withStatus(HttpStatus.TOO_MANY_REQUESTS)
                        .contentType(MediaType.APPLICATION_JSON)
                        .body(body));

        assertThatThrownBy(() -> sender.send(plainMail())).isExactlyInstanceOf(MailRateLimitedException.class);
    }

    @Test
    void 한도_초과_이름이어도_429가_아니면_일반_실패다() {
        server.expect(requestTo(RESEND + "/emails"))
                .andRespond(withStatus(HttpStatus.FORBIDDEN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .body("{\"name\":\"daily_quota_exceeded\"}"));

        assertThatThrownBy(() -> sender.send(plainMail())).isExactlyInstanceOf(MailSendException.class);
    }

    @Test
    void 응답이_429이고_Retry_After가_없으면_retryAfter가_비어_있다() {
        server.expect(requestTo(RESEND + "/emails")).andRespond(withStatus(HttpStatus.TOO_MANY_REQUESTS));

        assertThatThrownBy(() -> sender.send(plainMail()))
                .isInstanceOfSatisfying(
                        MailRateLimitedException.class,
                        e -> assertThat(e.retryAfter()).isEmpty());
    }

    @Test
    void Retry_After가_숫자가_아니면_retryAfter가_비어_있다() {
        server.expect(requestTo(RESEND + "/emails"))
                .andRespond(withStatus(HttpStatus.TOO_MANY_REQUESTS)
                        .header(HttpHeaders.RETRY_AFTER, "Wed, 21 Oct 2026 07:28:00 GMT"));

        assertThatThrownBy(() -> sender.send(plainMail()))
                .isInstanceOfSatisfying(
                        MailRateLimitedException.class,
                        e -> assertThat(e.retryAfter()).isEmpty());
    }

    @Test
    void 정기_메일_서비스는_MailRateLimitedException을_감싸지_않고_그대로_던진다() {
        server.expect(requestTo(RESEND + "/emails"))
                .andRespond(withStatus(HttpStatus.TOO_MANY_REQUESTS).header(HttpHeaders.RETRY_AFTER, "2"));
        server.expect(requestTo(RESEND + "/emails")).andRespond(withStatus(HttpStatus.TOO_MANY_REQUESTS));

        assertThatThrownBy(() -> daily.sendToSubscriber(digest, "reader@example.com", "tok-123"))
                .isInstanceOfSatisfying(
                        MailRateLimitedException.class,
                        e -> assertThat(e.retryAfter()).contains(Duration.ofSeconds(2)));
        assertThatThrownBy(() -> daily.sendPreview(new DigestSamples(BASE_URL).digestPreview()))
                .isInstanceOf(MailRateLimitedException.class);
    }

    @Test
    void 오류_응답이면_상태와_name만_예외_메시지와_로그에_남기고_message_칸과_주소는_남기지_않는다(CapturedOutput output) {
        server.expect(requestTo(RESEND + "/emails"))
                .andRespond(withStatus(HttpStatus.UNPROCESSABLE_CONTENT)
                        .contentType(MediaType.APPLICATION_JSON)
                        .body("{\"statusCode\":422,\"name\":\"validation_error\","
                                + "\"message\":\"Invalid `to` field: someone@example.com is not allowed\"}"));

        assertThatThrownBy(() -> sender.send(plainMail()))
                .isExactlyInstanceOf(MailSendException.class)
                .hasMessageContaining("422")
                .hasMessageContaining("validation_error")
                .hasMessageNotContaining("someone@example.com")
                .hasMessageNotContaining("Invalid")
                .hasMessageNotContaining("is not allowed");
        assertThat(output.getAll())
                .contains("422")
                .contains("validation_error")
                .doesNotContain("someone@example.com")
                .doesNotContain("is not allowed");
    }

    @Test
    void 오류_본문이_JSON이_아니면_상태만_남긴다(CapturedOutput output) {
        server.expect(requestTo(RESEND + "/emails"))
                .andRespond(withStatus(HttpStatus.BAD_GATEWAY)
                        .contentType(MediaType.TEXT_HTML)
                        .body("<html>bad gateway someone@example.com</html>"));

        assertThatThrownBy(() -> sender.send(plainMail()))
                .isExactlyInstanceOf(MailSendException.class)
                .hasMessageEndingWith("HTTP 502")
                .hasMessageNotContaining("someone@example.com");
        assertThat(output.getAll()).contains("HTTP 502").doesNotContain("someone@example.com");
    }

    @Test
    void 오류_name의_모양이_이상하면_남기지_않는다() {
        server.expect(requestTo(RESEND + "/emails"))
                .andRespond(withStatus(HttpStatus.BAD_REQUEST)
                        .contentType(MediaType.APPLICATION_JSON)
                        .body("{\"name\":\"someone@example.com bad\"}"));

        assertThatThrownBy(() -> sender.send(plainMail()))
                .hasMessageEndingWith("HTTP 400")
                .hasMessageNotContaining("someone@example.com");
    }

    @Test
    void API_키가_비어_있으면_만들어지지_않는다() {
        for (String blank : new String[] {null, "", "  "}) {
            assertThatThrownBy(() -> new ResendMailSender(RestClient.builder(), blank, RESEND))
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessageContaining("RESEND_API_KEY");
        }
    }

    @Test
    void Retry_After가_음수면_retryAfter가_비어_있다() {
        server.expect(requestTo(RESEND + "/emails"))
                .andRespond(withStatus(HttpStatus.TOO_MANY_REQUESTS).header(HttpHeaders.RETRY_AFTER, "-1"));

        assertThatThrownBy(() -> sender.send(plainMail()))
                .isInstanceOfSatisfying(
                        MailRateLimitedException.class,
                        e -> assertThat(e.retryAfter()).isEmpty());
    }

    @Test
    void HTTP_응답이_아닌_실패는_예외_종류만_남긴다() {
        server.expect(requestTo(RESEND + "/emails")).andRespond(request -> {
            throw new IOException("connection reset for someone@example.com");
        });

        assertThatThrownBy(() -> sender.send(plainMail()))
                .isExactlyInstanceOf(MailSendException.class)
                .hasMessage("Resend 발송 요청이 실패했습니다: ResourceAccessException");
    }
}
