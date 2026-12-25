package com.gitjoop.acceptance.support;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpRequest.BodyPublisher;
import java.net.http.HttpRequest.BodyPublishers;
import java.net.http.HttpResponse;
import java.net.http.HttpResponse.BodyHandlers;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Map;

/**
 * {@link RealServerTest}로 띄운 서버의 포트 하나에 HTTP/1.1 요청을 보낸다 (TE-034). 이동(303)은 따라가지 않는다. 경로는 이미
 * 인코딩한 글 그대로 보낸다({@code %00}이 그대로 나간다).
 */
public final class RealServerClient {

    private static final Duration TIMEOUT = Duration.ofSeconds(30);

    private final HttpClient http =
            HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1).build();
    private final int port;

    public RealServerClient(int port) {
        this.port = port;
    }

    public HttpResponse<String> get(String encodedPath) throws IOException, InterruptedException {
        return send(request(encodedPath).GET());
    }

    /** 폼 POST. {@code encodedForm}은 이미 인코딩한 본문이다. */
    public HttpResponse<String> postForm(String encodedPath, String encodedForm)
            throws IOException, InterruptedException {
        return post(
                encodedPath,
                Map.of("Content-Type", "application/x-www-form-urlencoded"),
                BodyPublishers.ofString(encodedForm));
    }

    /** {@code body}가 길이를 알면 {@code Content-Length}로, 모르면({@code contentLength() < 0}) chunked로 나간다. */
    public HttpResponse<String> post(String encodedPath, Map<String, String> headers, BodyPublisher body)
            throws IOException, InterruptedException {
        HttpRequest.Builder request = request(encodedPath).POST(body);
        headers.forEach(request::header);
        return send(request);
    }

    private HttpRequest.Builder request(String encodedPath) {
        return HttpRequest.newBuilder(URI.create("http://localhost:" + port + encodedPath))
                .timeout(TIMEOUT)
                .header("Accept", "text/html");
    }

    private HttpResponse<String> send(HttpRequest.Builder request) throws IOException, InterruptedException {
        return http.send(request.build(), BodyHandlers.ofString(StandardCharsets.UTF_8));
    }
}
