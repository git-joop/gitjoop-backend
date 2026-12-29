package com.gitjoop.logging;

import static org.assertj.core.api.Assertions.assertThat;

import com.gitjoop.acceptance.support.AcceptanceTest;
import com.gitjoop.acceptance.support.RealServerClient;
import com.gitjoop.acceptance.support.RealServerTest;
import java.net.http.HttpResponse;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.test.web.server.LocalServerPort;

/**
 * BE-156 수용 기준: 깨진 폼이나 쿼리 때문에 Tomcat이 받은 값을 예외로 찍어도, {@code @}가 {@code %40}인 주소가 콘솔에 남지 않는다
 * (F-030, DEC-15, 02-architecture.md §4.3 안전망).
 */
@RealServerTest
@ExtendWith(OutputCaptureExtension.class)
class EncodedEmailLogTest extends AcceptanceTest {

    @LocalServerPort
    int port;

    RealServerClient client;

    @BeforeEach
    void client() {
        client = new RealServerClient(port);
    }

    @ParameterizedTest
    @ValueSource(strings = {"=someone%40example.test", "%zz=someone%40example.test"})
    void 깨진_구독_폼은_400이고_주소를_가리고_저장하지_않는다(String form, CapturedOutput output) throws Exception {
        assertRejectedAndMasked(client.postForm("/subscribe", form), output);

        assertThat(jdbc.queryForObject("select count(*) from subscriber", Long.class))
                .isZero();
    }

    @Test
    void 깨진_수신_거부_폼은_400이고_주소를_가린다(CapturedOutput output) throws Exception {
        assertRejectedAndMasked(client.postForm("/unsubscribe", "=someone%40example.test"), output);
    }

    @Test
    void 깨진_인증_쿼리는_400이고_주소를_가린다(CapturedOutput output) throws Exception {
        assertRejectedAndMasked(client.get("/subscribe/verify?=someone%40example.test"), output);
    }

    private static void assertRejectedAndMasked(HttpResponse<String> response, CapturedOutput output) {
        assertThat(response.statusCode()).isEqualTo(400);
        assertThat(output.getAll())
                .as("예외가 실제로 찍힘")
                .contains("InvalidParameterException")
                .contains("<email>");
        assertThat(output.getAll()).doesNotContain("someone%40example.test").doesNotContain("someone@example.test");
    }
}
