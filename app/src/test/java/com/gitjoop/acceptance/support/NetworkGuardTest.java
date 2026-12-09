package com.gitjoop.acceptance.support;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.net.HttpURLConnection;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** 감시 장치 자체 확인: 외부로 가는 요청은 기록하고 막고, 루프백 연결은 그대로 둔다. */
class NetworkGuardTest {

    NetworkGuard guard;

    @BeforeEach
    void setUp() {
        guard = NetworkGuard.install();
        guard.clear();
    }

    @AfterEach
    void tearDown() {
        guard.clear();
    }

    @Test
    void HttpURLConnection_외부_요청을_기록하고_막는다() throws Exception {
        HttpURLConnection conn = (HttpURLConnection)
                URI.create("http://github.com/trending").toURL().openConnection();
        conn.setConnectTimeout(2_000);

        assertThatThrownBy(conn::getResponseCode).isInstanceOf(IOException.class);
        assertThat(guard.externalRequests()).extracting(URI::getHost).containsExactly("github.com");
    }

    @Test
    void JDK_HttpClient_외부_요청을_기록하고_막는다() {
        HttpClient client =
                HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(2)).build();
        HttpRequest request = HttpRequest.newBuilder(URI.create("https://api.github.com/repos/a/b"))
                .build();

        assertThatThrownBy(() -> client.send(request, HttpResponse.BodyHandlers.discarding()))
                .isInstanceOf(IOException.class);
        assertThat(guard.externalRequests()).extracting(URI::getHost).contains("api.github.com");
    }

    @Test
    void 루프백_연결은_기록하지_않는다() throws Exception {
        try (ServerSocket server = new ServerSocket(0, 1, InetAddress.getLoopbackAddress());
                Socket socket = new Socket("localhost", server.getLocalPort())) {
            assertThat(socket.isConnected()).isTrue();
        }
        assertThat(guard.externalRequests()).isEmpty();
    }
}
