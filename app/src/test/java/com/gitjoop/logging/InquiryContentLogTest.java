package com.gitjoop.logging;

import static org.assertj.core.api.Assertions.assertThat;

import com.gitjoop.acceptance.support.AcceptanceTest;
import com.gitjoop.acceptance.support.RealServerClient;
import com.gitjoop.acceptance.support.RealServerTest;
import com.gitjoop.acceptance.support.RecordingOperatorAlerts.Alert;
import com.gitjoop.core.port.AlertType;
import java.net.http.HttpRequest.BodyPublishers;
import java.net.http.HttpResponse;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.ActiveProfiles;

/**
 * BE-148 수용 기준: 실제 서버·DB·로그 설정에서 문의가 저장되고, 저장이나 폼 읽기가 실패해도 문의 내용이 콘솔에 남지 않는다
 * (02-architecture.md §4.3·§4.7). 문의 화면은 운영 프로필에서 닫혀 있어 {@code local}로 띄운다.
 */
@RealServerTest
@ActiveProfiles("local")
@ExtendWith(OutputCaptureExtension.class)
class InquiryContentLogTest extends AcceptanceTest {

    /** 인코딩이 필요 없는 글자만 써서 로그에 어떤 모양으로 남아도 찾는다. */
    static final String SECRET = "secretcontent0101234";

    @LocalServerPort
    int port;

    RealServerClient client;

    @BeforeEach
    void client() {
        client = new RealServerClient(port);
    }

    @AfterEach
    void 내용이_콘솔에_없다(CapturedOutput output) {
        assertThat(output.getAll()).doesNotContain(SECRET);
    }

    @Test
    void 보내면_303이고_1행과_알림_1통이_남는다() throws Exception {
        HttpResponse<String> response = client.postForm("/contact", "kind=bug&content=" + SECRET + "%0D%0A&website=");

        assertThat(response.statusCode()).isEqualTo(303);
        assertThat(response.headers().firstValue("Location"))
                .hasValueSatisfying(to -> assertThat(to).endsWith("/contact/sent"));
        assertThat(jdbc.queryForList("select content from inquiry where id = 1 and kind = 'BUG'", String.class))
                .containsExactly(SECRET);
        assertThat(operatorAlerts.ofType(AlertType.INQUIRY_RECEIVED))
                .singleElement()
                .extracting(Alert::content)
                .asString()
                .startsWith("[깃줍 운영] 새 문의 ")
                .contains("문의 1번, 오류 신고")
                .doesNotContain(SECRET);
        assertThat(client.get("/contact/sent").statusCode()).isEqualTo(200);
    }

    @Test
    void 알림을_보내지_못해도_303이고_행이_남는다(CapturedOutput output) throws Exception {
        operatorAlerts.failAll();

        assertThat(client.postForm("/contact", "content=" + SECRET).statusCode())
                .isEqualTo(303);

        assertThat(jdbc.queryForObject("select count(*) from inquiry", Long.class))
                .isEqualTo(1);
        assertThat(output.getAll()).contains("새 문의 알림 실패: inquiryId=1, error=OperatorAlertException");
    }

    /** 다음 번호가 이미 쓰여 실제 DB가 거절한다. */
    @Test
    void 저장에_실패하면_500_화면이고_화면에도_내용이_없다(CapturedOutput output) throws Exception {
        jdbc.update("insert into inquiry (id, kind, content, received_at) values (1, 'BUG', '앞선 글', '2026-01-01')");

        HttpResponse<String> response = client.postForm("/contact", "content=" + SECRET);

        assertThat(response.statusCode()).isEqualTo(500);
        assertThat(response.body()).contains("잠시 문제가 생겼어요").doesNotContain(SECRET);
        assertThat(operatorAlerts.sent()).isEmpty();
        assertThat(output.getAll())
                .as("DB 오류가 실제로 찍힘")
                .contains("inquiry_pkey")
                .contains("문의를 저장하지 못함: DataIntegrityViolationException ← ");
    }

    /** 이런 폼은 Tomcat이 읽다가 폼 내용이 든 예외를 던진다. */
    @ParameterizedTest
    @ValueSource(
            strings = {
                "kind=bug&content=" + SECRET + "%zz",
                "content=" + SECRET + "%ff%fe",
                "=" + SECRET,
                "content=" + SECRET + "&website=%zz"
            })
    void 깨진_폼은_400이고_저장하지_않는다(String form, CapturedOutput output) throws Exception {
        HttpResponse<String> response = client.postForm("/contact", form);

        assertUnreadable(response, output);
    }

    @Test
    void 너무_큰_폼은_400이고_저장하지_않는다(CapturedOutput output) throws Exception {
        assertUnreadable(client.postForm("/contact", "content=" + SECRET.repeat(150_000)), output);
    }

    private void assertUnreadable(HttpResponse<String> response, CapturedOutput output) {
        assertThat(response.statusCode()).isEqualTo(400);
        assertThat(response.body()).contains("주울 게 없는 곳이에요").doesNotContain(SECRET);
        assertThat(output.getAll()).contains("문의 폼을 읽지 못함: InvalidParameterException");
        assertThat(jdbc.queryForObject("select count(*) from inquiry", Long.class))
                .isZero();
    }

    /** 브라우저 폼은 보내지 않는 모양. 내용이 파일로 오면 내용이 없는 것으로 본다. */
    @ParameterizedTest
    @ValueSource(
            strings = {
                "--b\r\nContent-Disposition: form-data; name=\"content\"; filename=\"" + SECRET
                        + ".txt\"\r\nContent-Type: text/plain\r\n\r\n" + SECRET + "\r\n--b--\r\n",
                "--b\r\n" + SECRET
            })
    void 여러_부분_폼의_파일이나_깨진_본문은_400이고_저장하지_않는다(String body) throws Exception {
        HttpResponse<String> response = client.post(
                "/contact", Map.of("Content-Type", "multipart/form-data; boundary=b"), BodyPublishers.ofString(body));

        assertThat(response.statusCode()).isEqualTo(400);
        assertThat(response.body()).doesNotContain(SECRET);
        assertThat(jdbc.queryForObject("select count(*) from inquiry", Long.class))
                .isZero();
    }
}
