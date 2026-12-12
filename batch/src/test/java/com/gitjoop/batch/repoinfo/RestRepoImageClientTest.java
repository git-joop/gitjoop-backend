package com.gitjoop.batch.repoinfo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.awt.Color;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URI;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.web.client.RestClient;

/**
 * BE-068: 토큰 없는 이미지 클라이언트(02-architecture.md §2.7 ③, 01-backend-setup.md §4.2). 실제 이미지 서버 대신 빈 포트에 띄운 JDK
 * HttpServer로 확인한다.
 */
class RestRepoImageClientTest {

    static final byte[] PNG = TestImages.opaquePng(40, 20, Color.BLUE);

    HttpServer server;
    final List<String> paths = Collections.synchronizedList(new ArrayList<>());
    final List<Map<String, List<String>>> headers = Collections.synchronizedList(new ArrayList<>());
    RestRepoImageClient client;

    @BeforeEach
    void start() throws IOException {
        server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.createContext("/png", ex -> respond(ex, 200, "image/png", PNG, true));
        server.createContext("/jpeg", ex -> respond(ex, 200, "IMAGE/JPEG; name=cat", PNG, true));
        server.createContext("/gif", ex -> respond(ex, 200, "image/gif", PNG, true));
        server.createContext("/webp", ex -> respond(ex, 200, "image/webp", PNG, true));
        server.createContext("/html", ex -> respond(ex, 200, "text/html", PNG, true));
        server.createContext("/broken", ex -> respond(ex, 200, "image/png; charset=binary", PNG, true));
        server.createContext("/none", ex -> respond(ex, 200, null, PNG, true));
        server.createContext(
                "/exact", ex -> respond(ex, 200, "image/png", new byte[RestRepoImageClient.MAX_BYTES], true));
        server.createContext(
                "/big-length", ex -> respond(ex, 200, "image/png", new byte[RestRepoImageClient.MAX_BYTES + 1], true));
        server.createContext(
                "/big-chunked",
                ex -> respond(ex, 200, "image/png", new byte[RestRepoImageClient.MAX_BYTES + 1], false));
        server.createContext("/redirect", ex -> {
            remember(ex);
            ex.getResponseHeaders().add("Location", base() + "/png");
            ex.sendResponseHeaders(302, -1);
            ex.close();
        });
        server.createContext("/missing", ex -> respond(ex, 404, "image/png", PNG, true));
        server.start();
        client = new RestRepoImageClient(RestClient.builder());
    }

    @AfterEach
    void stop() {
        server.stop(0);
    }

    @Test
    void 허용한_Content_Type이면_본문을_받고_Authorization_머리를_보내지_않는다() {
        DownloadedImage png = client.download(uri("/png"));
        DownloadedImage jpeg = client.download(uri("/jpeg"));
        DownloadedImage gif = client.download(uri("/gif"));

        assertThat(png.bytes()).isEqualTo(PNG);
        assertThat(png.contentType()).isEqualTo("image/png");
        assertThat(jpeg.contentType()).isEqualTo("image/jpeg");
        assertThat(gif.contentType()).isEqualTo("image/gif");
        assertThat(headers)
                .hasSize(3)
                .allSatisfy(h -> assertThat(h.keySet()).noneMatch(name -> name.equalsIgnoreCase("Authorization")));
    }

    @Test
    void 허용하지_않는_Content_Type이나_없는_Content_Type은_받지_않는다() {
        for (String path : List.of("/webp", "/html", "/broken", "/none")) {
            assertThatThrownBy(() -> client.download(uri(path)))
                    .as(path)
                    .isInstanceOf(RepoImageException.class)
                    .hasMessageContaining("Content-Type");
        }
    }

    @Test
    void 정확히_2MB는_받고_넘으면_길이가_있든_없든_멈춘다() {
        assertThat(client.download(uri("/exact")).bytes()).hasSize(2 * 1024 * 1024);
        assertThatThrownBy(() -> client.download(uri("/big-length")))
                .isInstanceOf(RepoImageException.class)
                .hasMessageContaining("넘음");
        assertThatThrownBy(() -> client.download(uri("/big-chunked")))
                .isInstanceOf(RepoImageException.class)
                .hasMessageContaining("읽기를 멈춤");
    }

    @Test
    void 리다이렉트를_따르지_않는다() {
        assertThatThrownBy(() -> client.download(uri("/redirect")))
                .isInstanceOf(RepoImageException.class)
                .hasMessageContaining("HTTP 302");

        assertThat(paths).containsExactly("/redirect");
    }

    @Test
    void 응답이_200이_아니거나_연결하지_못하면_실패한다() {
        assertThatThrownBy(() -> client.download(uri("/missing")))
                .isInstanceOf(RepoImageException.class)
                .hasMessageContaining("HTTP 404");
        URI closed = uri("/png");
        server.stop(0);
        assertThatThrownBy(() -> client.download(closed)).isInstanceOf(RepoImageException.class);
    }

    @Test
    void 연결_5초_읽기_20초() {
        assertThat(RestRepoImageClient.CONNECT_TIMEOUT).isEqualTo(Duration.ofSeconds(5));
        assertThat(RestRepoImageClient.READ_TIMEOUT).isEqualTo(Duration.ofSeconds(20));
    }

    String base() {
        return "http://" + server.getAddress().getHostString() + ":"
                + server.getAddress().getPort();
    }

    URI uri(String path) {
        return URI.create(base() + path);
    }

    void remember(HttpExchange ex) {
        paths.add(ex.getRequestURI().getPath());
        headers.add(Map.copyOf(ex.getRequestHeaders()));
    }

    void respond(HttpExchange ex, int status, String contentType, byte[] body, boolean withLength) throws IOException {
        remember(ex);
        if (contentType != null) {
            ex.getResponseHeaders().add("Content-Type", contentType);
        }
        ex.sendResponseHeaders(status, withLength ? body.length : 0);
        try (OutputStream out = ex.getResponseBody()) {
            out.write(body);
        } catch (IOException e) {
            // 클라이언트가 읽기를 멈추면 쓰기가 끊길 수 있다.
        } finally {
            ex.close();
        }
    }
}
