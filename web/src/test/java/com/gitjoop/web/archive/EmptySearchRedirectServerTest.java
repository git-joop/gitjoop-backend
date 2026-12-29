package com.gitjoop.web.archive;

import static org.assertj.core.api.Assertions.assertThat;

import com.gitjoop.core.config.CoreConfiguration;
import com.gitjoop.core.site.SiteViewConfiguration;
import com.gitjoop.core.theme.ThemeConfiguration;
import com.gitjoop.mail.render.MailTemplateRenderer;
import com.gitjoop.web.WebSliceTest;
import com.gitjoop.web.WebTestApplication;
import java.io.IOException;
import java.net.InetAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Locale;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;

/**
 * BE-150 (02-architecture.md §6.7): 실제 서블릿 서버의 303은 요청의 {@code Host}와 매개변수 값이 무엇이든 {@code /archive}로만 가고
 * 머리 줄이 늘지 않는다. {@code Host}를 마음대로 보내려고 소켓에 바로 쓴다.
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
class EmptySearchRedirectServerTest {

    @LocalServerPort
    int port;

    @ParameterizedTest
    @CsvSource({
        "q=pdf, /archive?q=pdf",
        "q=a+b&cat=&lang=&sort=, /archive?q=a%20b",
        "q=//evil.example, /archive?q=%2F%2Fevil.example",
        "q=https://evil.example/, /archive?q=https%3A%2F%2Fevil.example%2F",
        "q=a%0D%0ASet-Cookie:%20x=1, /archive?q=a%0D%0ASet-Cookie%3A%20x%3D1",
        "q=a&page=%0D%0A%0D%0Ax&sort=@evil.example, /archive?q=a&sort=%40evil.example&page=%0D%0A%0D%0Ax",
        "q=a%00b, /archive?q=a%00b",
        "lang=%7Bx%7D&cat=../..//evil, /archive?cat=..%2F..%2F%2Fevil&lang=%7Bx%7D"
    })
    void 어떤_값과_Host로도_archive로만_간다(String query, String location) throws Exception {
        List<String> head = head("/archive?" + query + "&find=1");

        assertThat(head.getFirst()).startsWith("HTTP/1.1 303");
        assertThat(head)
                .filteredOn(l -> l.toLowerCase(Locale.ROOT).startsWith("location:"))
                .containsExactly("Location: " + location);
        assertThat(head).contains("Cache-Control: no-store");
        assertThat(head).noneMatch(l -> l.startsWith("Set-Cookie"));
        assertThat(String.join("\n", head)).doesNotContain("host.example");
    }

    private List<String> head(String target) throws IOException {
        try (Socket socket = new Socket(InetAddress.getLoopbackAddress(), port)) {
            socket.setSoTimeout(10_000);
            socket.getOutputStream()
                    .write(("GET " + target + " HTTP/1.1\r\nHost: host.example\r\nX-Forwarded-Host: host.example\r\n"
                                    + "Accept: text/html\r\nConnection: close\r\n\r\n")
                            .getBytes(StandardCharsets.US_ASCII));
            String response = new String(socket.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
            return response.substring(0, response.indexOf("\r\n\r\n")).lines().toList();
        }
    }
}
