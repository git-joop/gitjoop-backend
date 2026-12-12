package com.gitjoop.web.archive;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.BDDMockito.given;

import com.gitjoop.core.config.CoreConfiguration;
import com.gitjoop.core.site.SiteViewConfiguration;
import com.gitjoop.core.theme.ThemeConfiguration;
import com.gitjoop.core.view.archive.ArchiveQueryService;
import com.gitjoop.mail.render.MailTemplateRenderer;
import com.gitjoop.web.WebSliceTest;
import com.gitjoop.web.WebTestApplication;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;

/**
 * BE-011 수용 기준을 실제 서블릿 컨테이너(오류 디스패치 포함)로 확인한다: 없는 주소는 404 + {@code error/404} HTML,
 * 처리되지 않은 예외는 500 + {@code error/500} HTML. DB는 쓰지 않으므로 JPA·Flyway 자동 설정을 끄고,
 * 서비스 목은 {@link WebSliceTest.ControllerServiceMocks} 한 곳의 목록을 같이 쓴다(컨트롤러를 더하는 티켓이 이 파일을 고치지 않게).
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
class ErrorPageServerTest {

    @LocalServerPort
    int port;

    @Autowired
    ArchiveQueryService archive;

    final HttpClient http = HttpClient.newHttpClient();

    @Test
    void 없는_주소는_404와_error_404_HTML이다() throws Exception {
        HttpResponse<String> response = get("/no-such-page", "text/html");

        assertThat(response.statusCode()).isEqualTo(404);
        assertHtml(response);
    }

    @Test
    void 브라우저가_아닌_Accept로_없는_주소를_열어도_JSON이_아니다() throws Exception {
        HttpResponse<String> response = get("/no-such-page", "*/*");

        assertThat(response.statusCode()).isEqualTo(404);
        assertHtml(response);
    }

    @Test
    void 처리되지_않은_예외는_500과_error_500_HTML이다() throws Exception {
        given(archive.archive()).willThrow(new IllegalStateException("DB down"));

        HttpResponse<String> response = get("/archive", "text/html");

        assertThat(response.statusCode()).isEqualTo(500);
        assertHtml(response);
        assertThat(response.body()).doesNotContain("DB down");
    }

    private HttpResponse<String> get(String path, String accept) throws Exception {
        HttpRequest request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
                .header("Accept", accept)
                .GET()
                .build();
        return http.send(request, HttpResponse.BodyHandlers.ofString());
    }

    /** 템플릿은 프론트엔드(FE-002·FE-003)가 채우므로 내용 대신 HTML인지만 본다(모델 값은 ErrorPageControllerTest). */
    private static void assertHtml(HttpResponse<String> response) {
        assertThat(response.headers().firstValue("Content-Type"))
                .hasValueSatisfying(type -> assertThat(type).startsWith("text/html"));
        assertThat(response.body()).contains("<html").doesNotStartWith("{");
    }
}
