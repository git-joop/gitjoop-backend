package com.gitjoop.acceptance.web;

import static org.assertj.core.api.Assertions.assertThat;

import com.gitjoop.acceptance.support.AcceptanceTest;
import com.gitjoop.acceptance.support.RealServerClient;
import com.gitjoop.acceptance.support.RealServerTest;
import java.io.ByteArrayInputStream;
import java.net.URLEncoder;
import java.net.http.HttpRequest.BodyPublisher;
import java.net.http.HttpRequest.BodyPublishers;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.test.web.server.LocalServerPort;

/** BE-160: 공개 포트의 폼 본문은 32KB까지 받는다 (F-030, DEC-15, 02-architecture.md §4.3 "폼 본문 크기"). */
@RealServerTest
@ExtendWith(OutputCaptureExtension.class)
@DisplayName("폼 본문 크기")
class FormBodySizeAcceptanceTest extends AcceptanceTest {

    private static final int LIMIT = 32_768;
    private static final String READER = "formsizereader@example.com";
    private static final String PADDING = "formsizepadding";
    private static final String TOO_LONG = "1,000자까지 적을 수 있어요.";

    @LocalServerPort
    private int port;

    private RealServerClient server;

    @BeforeEach
    void connect() {
        server = new RealServerClient(port);
    }

    @Test
    @DisplayName("구독 폼이 정확히 32KB면 길이를 알리든 알리지 않든(chunked) 지금처럼 처리된다")
    void formAtTheLimitIsHandled() throws Exception {
        assertAccepted(sendKnownLength("/subscribe", subscribeForm(LIMIT)));
        assertThat(subscribers()).containsExactly(READER);

        jdbc.update("delete from subscriber");
        assertAccepted(sendChunked("/subscribe", subscribeForm(LIMIT)));
        assertThat(subscribers()).containsExactly(READER);
    }

    @Test
    @DisplayName("구독 폼이 32KB를 1바이트 넘으면 길이를 알린 요청은 413이고, 저장되지 않고, 보낸 값이 콘솔에 없다")
    void tooLargeFormWithLengthIsRefused(CapturedOutput output) throws Exception {
        assertTooLarge(sendKnownLength("/subscribe", subscribeForm(LIMIT + 1)), output);
    }

    @Test
    @DisplayName("구독 폼이 32KB를 1바이트 넘으면 길이를 알리지 않은 요청(chunked)도 413이고, 저장되지 않고, 보낸 값이 콘솔에 없다")
    void tooLargeChunkedFormIsRefused(CapturedOutput output) throws Exception {
        assertTooLarge(sendChunked("/subscribe", subscribeForm(LIMIT + 1)), output);
    }

    @Test
    @DisplayName("한글 1,000자 문의는 저장된다")
    void longestInquiryIsStored() throws Exception {
        String content = "가".repeat(1_000);

        assertThat(sendKnownLength("/contact", inquiryForm(content)).statusCode())
                .isEqualTo(303);

        assertThat(inquiries()).containsExactly(content);
    }

    @Test
    @DisplayName("한글 3,000자 문의는 400이고 안내와 적은 글이 화면에 남는다")
    void tooLongInquiryKeepsTheText() throws Exception {
        String content = "나".repeat(3_000);

        HttpResponse<String> response = sendKnownLength("/contact", inquiryForm(content));

        assertThat(response.statusCode()).isEqualTo(400);
        Document page = Jsoup.parse(response.body());
        assertThat(page.select(".field__error").eachText()).containsExactly(TOO_LONG);
        assertThat(page.expectFirst("textarea[name=content]").val()).isEqualTo(content);
        assertThat(inquiries()).isEmpty();
    }

    @Test
    @DisplayName("32KB를 넘는 문의는 400이고 저장되지 않는다")
    void tooLargeInquiryIsRefused() throws Exception {
        String form = padded(inquiryForm("다".repeat(1_000)), LIMIT + 1);

        assertThat(sendKnownLength("/contact", form).statusCode()).isEqualTo(400);
        assertThat(sendChunked("/contact", form).statusCode()).isEqualTo(400);

        assertThat(inquiries()).isEmpty();
    }

    private static void assertAccepted(HttpResponse<String> response) {
        assertThat(response.statusCode()).isEqualTo(303);
        assertThat(response.headers().firstValue("Location"))
                .hasValueSatisfying(to -> assertThat(to).endsWith("/subscribe/sent"));
    }

    private void assertTooLarge(HttpResponse<String> response, CapturedOutput output) {
        assertThat(response.statusCode()).isEqualTo(413);
        assertThat(subscribers()).isEmpty();
        assertThat(output.getAll())
                .as("예외가 실제로 찍힘")
                .contains("InvalidParameterException")
                .doesNotContain(READER)
                .doesNotContain(encoded(READER))
                .doesNotContain(PADDING);
    }

    private HttpResponse<String> sendKnownLength(String path, String form) throws Exception {
        BodyPublisher publisher = BodyPublishers.ofString(form, StandardCharsets.US_ASCII);
        assertThat(publisher.contentLength()).isEqualTo(form.length());
        return send(path, publisher);
    }

    private HttpResponse<String> sendChunked(String path, String form) throws Exception {
        BodyPublisher publisher =
                BodyPublishers.ofInputStream(() -> new ByteArrayInputStream(form.getBytes(StandardCharsets.US_ASCII)));
        assertThat(publisher.contentLength()).as("길이를 모르는 본문").isNegative();
        return send(path, publisher);
    }

    private HttpResponse<String> send(String path, BodyPublisher publisher) throws Exception {
        return server.post(path, Map.of("Content-Type", "application/x-www-form-urlencoded"), publisher);
    }

    private static String subscribeForm(int bytes) {
        return padded("email=" + encoded(READER) + "&consent=true", bytes);
    }

    private static String inquiryForm(String content) {
        return "kind=bug&content=" + encoded(content) + "&website=";
    }

    /** 쓰지 않는 칸을 덧붙여 정확히 {@code bytes}바이트로 만든 폼. */
    private static String padded(String form, int bytes) {
        String head = form + "&unused=" + PADDING;
        String body = head + "a".repeat(bytes - head.length());
        assertThat(body.getBytes(StandardCharsets.UTF_8)).hasSize(bytes);
        return body;
    }

    private static String encoded(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8);
    }

    private List<String> subscribers() {
        return jdbc.queryForList("select email from subscriber", String.class);
    }

    private List<String> inquiries() {
        return jdbc.queryForList("select content from inquiry order by id", String.class);
    }
}
