package com.gitjoop.admin;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.gitjoop.core.testsupport.PostgresContainerConfiguration;
import com.gitjoop.core.testsupport.TestGitjoopProperties;
import com.gitjoop.web.admin.access.AdminConnector;
import jakarta.servlet.http.HttpServletRequest;
import java.io.IOException;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.NetworkInterface;
import java.net.Socket;
import java.net.SocketException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.Optional;
import org.apache.catalina.connector.Connector;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.BeanFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.TypeExcludeFilter;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestComponent;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.boot.tomcat.TomcatWebServer;
import org.springframework.boot.web.server.context.WebServerApplicationContext;
import org.springframework.context.annotation.Import;
import org.springframework.core.type.classreading.SimpleMetadataReaderFactory;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * BE-037 수용 기준을 앱 전체·실제 서블릿 서버로 확인한다({@code RANDOM_PORT}, {@code gitjoop.admin.port=0}):
 * 관리 커넥터가 설정한 주소에 열리고, 일반 포트의 {@code /admin/…}은 404, 관리 포트의 {@code /admin/…}은 테스트 컨트롤러까지 간다.
 * 관리 컨트롤러는 BE-041이 만들므로 이 테스트 전용 {@link ProbeController}를 올린다.
 */
class AdminPortServerTest {

    static final HttpClient HTTP = HttpClient.newHttpClient();

    @DynamicPropertySource
    static void gitjoopProperties(DynamicPropertyRegistry registry) {
        TestGitjoopProperties.asMap(TestGitjoopProperties.requiredAndSecrets())
                .forEach((key, value) -> registry.add(key, () -> value));
    }

    @Nested
    @SpringBootTest(
            webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
            properties = {"gitjoop.schedule.enabled=false", "gitjoop.admin.port=0"})
    @Import({PostgresContainerConfiguration.class, ProbeController.class})
    class 기본_주소 {

        @LocalServerPort
        int webPort;

        @Autowired
        AdminConnector admin;

        @Autowired
        WebServerApplicationContext context;

        @Test
        void 관리_커넥터가_127_0_0_1의_무작위_포트에_열린다() {
            Connector connector = adminConnector(context);

            assertThat(connector.getProperty("address")).hasToString("/127.0.0.1");
            assertThat(admin.localPort()).hasValue(connector.getLocalPort());
            assertThat(connector.getLocalPort()).isPositive().isNotEqualTo(webPort);
        }

        @Test
        void 일반_포트의_admin_경로는_404다() throws Exception {
            HttpResponse<String> response = get(webPort, "/admin/access-probe");

            assertThat(response.statusCode()).isEqualTo(404);
            assertThat(response.body()).contains("<html").doesNotContain(ProbeController.REPLY);
        }

        @Test
        void 관리_포트의_admin_경로는_테스트_컨트롤러까지_간다() throws Exception {
            HttpResponse<String> response = get(adminPort(), "/admin/access-probe");

            assertThat(response.statusCode()).isEqualTo(200);
            assertThat(response.body()).isEqualTo(ProbeController.REPLY);
        }

        @Test
        void 관리_포트의_관리_경로_밖은_404_오류_화면이다() throws Exception {
            HttpResponse<String> response = get(adminPort(), "/archive");

            assertThat(response.statusCode()).isEqualTo(404);
            assertThat(response.headers().firstValue("Content-Type"))
                    .hasValueSatisfying(type -> assertThat(type).startsWith("text/html"));
        }

        /** BE-154 */
        @Test
        void 사이트맵과_robots_txt는_일반_포트에서만_나오고_관리_포트에서는_404다() throws Exception {
            for (String path : new String[] {"/sitemap.xml", "/robots.txt"}) {
                assertThat(get(webPort, path).statusCode()).as(path).isEqualTo(200);
                assertThat(get(adminPort(), path).statusCode()).as(path).isEqualTo(404);
            }
        }

        @Test
        void 루프백이_아닌_주소로는_관리_포트에_닿지_않는다() {
            Optional<InetAddress> outside = nonLoopbackAddress();
            Assumptions.assumeTrue(outside.isPresent(), "루프백이 아닌 IPv4 주소가 없는 환경");

            assertThatThrownBy(() -> {
                        try (Socket socket = new Socket()) {
                            socket.connect(new InetSocketAddress(outside.get(), adminPort()), 2_000);
                        }
                    })
                    .isInstanceOf(IOException.class);
        }

        @Test
        void 테스트_컨트롤러는_앱의_컴포넌트_스캔에서_빠진다(@Autowired BeanFactory beanFactory) throws Exception {
            // @SpringBootApplication의 스캔이 쓰는 필터와 같은 것: 테스트 컨텍스트가 등록한 TestTypeExcludeFilter에 맡긴다.
            TypeExcludeFilter scanFilter = new TypeExcludeFilter();
            scanFilter.setBeanFactory(beanFactory);
            SimpleMetadataReaderFactory readers = new SimpleMetadataReaderFactory();

            assertThat(scanFilter.match(readers.getMetadataReader(ProbeController.class.getName()), readers))
                    .isTrue();
        }

        private int adminPort() {
            return admin.localPort().orElseThrow();
        }
    }

    @Nested
    @SpringBootTest(
            webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
            properties = {"gitjoop.schedule.enabled=false", "gitjoop.admin.port=0", "gitjoop.admin.address=0.0.0.0"})
    @Import({PostgresContainerConfiguration.class, ProbeController.class})
    class 모든_주소 {

        @Autowired
        AdminConnector admin;

        @Autowired
        WebServerApplicationContext context;

        @Test
        void address가_0_0_0_0이면_그_주소로_열린다() throws Exception {
            Connector connector = adminConnector(context);

            assertThat(connector.getProperty("address")).hasToString("/0.0.0.0");
            HttpResponse<String> response = get(admin.localPort().orElseThrow(), "/admin/access-probe");
            assertThat(response.statusCode()).isEqualTo(200);
        }
    }

    /** 일반 커넥터 말고 더해진 커넥터(관리 커넥터). */
    static Connector adminConnector(WebServerApplicationContext context) {
        TomcatWebServer server = (TomcatWebServer) context.getWebServer();
        Connector[] connectors = server.getTomcat().getService().findConnectors();
        assertThat(connectors).hasSize(2);
        return connectors[1];
    }

    /** 터널로 연 브라우저처럼 {@code Host: localhost:{포트}}로 보낸다(HttpClient가 주소에서 만든다). */
    static HttpResponse<String> get(int port, String path) throws Exception {
        HttpRequest request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
                .header("Accept", "text/html")
                .GET()
                .build();
        return HTTP.send(request, HttpResponse.BodyHandlers.ofString());
    }

    static Optional<InetAddress> nonLoopbackAddress() {
        try {
            return NetworkInterface.networkInterfaces()
                    .filter(nic -> {
                        try {
                            return nic.isUp() && !nic.isLoopback();
                        } catch (SocketException e) {
                            return false;
                        }
                    })
                    .flatMap(NetworkInterface::inetAddresses)
                    .filter(address -> address instanceof Inet4Address && !address.isLoopbackAddress())
                    .findFirst();
        } catch (SocketException e) {
            return Optional.empty();
        }
    }

    /**
     * 테스트 전용 관리 경로 컨트롤러. BE-041의 실제 관리 경로와 겹치지 않는 주소만 쓴다. 바깥 클래스에 {@code @Test}가 없어
     * Boot가 테스트 클래스로 보지 않으므로 {@link TestComponent}를 붙여 app의 다른 테스트 컴포넌트 스캔에서 뺀다
     * ({@code TestTypeExcludeFilter}). 이 테스트만 {@code @Import}로 올린다.
     */
    @TestComponent
    @RestController
    static class ProbeController {

        static final String REPLY = "admin-probe";

        @RequestMapping("/admin/access-probe")
        String probe(HttpServletRequest request) {
            return REPLY;
        }
    }
}
