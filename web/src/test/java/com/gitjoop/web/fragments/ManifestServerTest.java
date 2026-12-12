package com.gitjoop.web.fragments;

import static org.assertj.core.api.Assertions.assertThat;

import com.gitjoop.core.config.CoreConfiguration;
import com.gitjoop.core.site.SiteViewConfiguration;
import com.gitjoop.core.theme.ThemeConfiguration;
import com.gitjoop.mail.render.MailTemplateRenderer;
import com.gitjoop.web.WebSliceTest;
import com.gitjoop.web.WebTestApplication;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;

/** BE-060 수용 기준을 실제 서블릿 컨테이너로 확인한다: {@code /site.webmanifest}는 {@code application/manifest+json}이다. */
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
class ManifestServerTest {

    @LocalServerPort
    int port;

    @Test
    void manifest가_application_manifest_json으로_나온다() throws Exception {
        HttpRequest request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/site.webmanifest"))
                .GET()
                .build();

        HttpResponse<String> response = HttpClient.newHttpClient().send(request, HttpResponse.BodyHandlers.ofString());

        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(response.headers().firstValue("Content-Type"))
                .hasValueSatisfying(type -> assertThat(MediaType.parseMediaType(type)
                                .isCompatibleWith(MediaType.parseMediaType("application/manifest+json")))
                        .isTrue());
    }
}
