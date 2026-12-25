package com.gitjoop.web.webhook;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verifyNoInteractions;

import com.gitjoop.core.config.CoreConfiguration;
import com.gitjoop.core.site.SiteViewConfiguration;
import com.gitjoop.core.theme.ThemeConfiguration;
import com.gitjoop.mail.bounce.BounceService;
import com.gitjoop.mail.render.MailTemplateRenderer;
import com.gitjoop.web.WebSliceTest;
import com.gitjoop.web.WebTestApplication;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;

/**
 * BE-115: 실제 서블릿 컨테이너에서도 본문을 기다리지 않고 답하는지 본다. 본문을 다 보내지 않은 채 응답을 기다리므로, 컨트롤러 앞의
 * 필터·폼·multipart 처리가 본문을 읽으면 응답이 오지 않아 시간 초과로 실패한다. 형식({@code Content-Type})은 보내는 쪽이 마음대로 정할 수
 * 있어 세 가지를 모두 본다.
 */
@SpringBootTest(
        classes = WebTestApplication.class,
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {
            "spring.autoconfigure.exclude="
                    + "org.springframework.boot.jdbc.autoconfigure.DataSourceAutoConfiguration,"
                    + "org.springframework.boot.hibernate.autoconfigure.HibernateJpaAutoConfiguration,"
                    + "org.springframework.boot.flyway.autoconfigure.FlywayAutoConfiguration,"
                    + "org.springframework.boot.data.jpa.autoconfigure.DataJpaRepositoriesAutoConfiguration",
            "gitjoop.public-base-url=https://gitjoop.test",
            "gitjoop.mail.operator-address=operator@gitjoop.test",
            "gitjoop.mail.from-address=hello@gitjoop.test",
            "gitjoop.admin.port=0"
        })
@Import({CoreConfiguration.class, SiteViewConfiguration.class, ThemeConfiguration.class, MailTemplateRenderer.class})
@WebSliceTest.ControllerServiceMocks
class ResendWebhookServerTest {

    private static final int LIMIT = 65_536;
    private static final String SIGNATURE_HEADERS =
            "svix-id: msg_1\r\nsvix-timestamp: 1764460800\r\nsvix-signature: v1,sig\r\n";

    @LocalServerPort
    int port;

    @Autowired
    BounceService bounces;

    @ParameterizedTest
    @ValueSource(
            strings = {"application/json", "application/x-www-form-urlencoded", "multipart/form-data; boundary=gitjoop"
            })
    void 서명_헤더가_없으면_본문을_기다리지_않고_401이다(String contentType) throws Exception {
        assertThat(statusLine(contentType, "Content-Length: 1000\r\n", "")).contains(" 401");

        verifyNoInteractions(bounces);
    }

    @ParameterizedTest
    @ValueSource(
            strings = {"application/json", "application/x-www-form-urlencoded", "multipart/form-data; boundary=gitjoop"
            })
    void 알린_길이가_65537이면_본문을_기다리지_않고_413이다(String contentType) throws Exception {
        assertThat(statusLine(contentType, SIGNATURE_HEADERS + "Content-Length: " + (LIMIT + 1) + "\r\n", ""))
                .contains(" 413");

        verifyNoInteractions(bounces);
    }

    @ParameterizedTest
    @ValueSource(
            strings = {"application/json", "application/x-www-form-urlencoded", "multipart/form-data; boundary=gitjoop"
            })
    void 길이를_알리지_않으면_65537바이트까지만_받고_413이다(String contentType) throws Exception {
        String unfinishedChunk = Integer.toHexString(LIMIT + 1).concat("\r\n").concat("a".repeat(LIMIT + 1));

        assertThat(statusLine(contentType, SIGNATURE_HEADERS + "Transfer-Encoding: chunked\r\n", unfinishedChunk))
                .contains(" 413");

        verifyNoInteractions(bounces);
    }

    private String statusLine(String contentType, String headers, String body) throws IOException {
        try (Socket socket = new Socket(InetAddress.getLoopbackAddress(), port)) {
            socket.setSoTimeout(5_000);
            OutputStream out = socket.getOutputStream();
            out.write(("POST /webhooks/resend HTTP/1.1\r\nHost: localhost\r\nContent-Type: " + contentType + "\r\n"
                            + headers + "\r\n" + body)
                    .getBytes(StandardCharsets.UTF_8));
            out.flush();
            BufferedReader in =
                    new BufferedReader(new InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8));
            return in.readLine();
        }
    }
}
