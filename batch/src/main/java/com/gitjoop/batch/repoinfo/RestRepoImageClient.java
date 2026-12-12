package com.gitjoop.batch.repoinfo;

import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.time.Duration;
import java.util.Locale;
import java.util.Set;
import org.springframework.http.HttpHeaders;
import org.springframework.http.InvalidMediaTypeException;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

@Component
public class RestRepoImageClient implements RepoImageClient {

    static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(5);
    static final Duration READ_TIMEOUT = Duration.ofSeconds(20);
    static final int MAX_BYTES = 2 * 1024 * 1024;
    static final Set<String> ALLOWED_TYPES = Set.of("image/png", "image/jpeg", "image/gif");

    private final RestClient restClient;

    public RestRepoImageClient(RestClient.Builder builder) {
        this.restClient = builder.requestFactory(requestFactory()).build();
    }

    static JdkClientHttpRequestFactory requestFactory() {
        HttpClient httpClient = HttpClient.newBuilder()
                .connectTimeout(CONNECT_TIMEOUT)
                .followRedirects(HttpClient.Redirect.NEVER)
                .build();
        JdkClientHttpRequestFactory requestFactory = new JdkClientHttpRequestFactory(httpClient);
        requestFactory.setReadTimeout(READ_TIMEOUT);
        return requestFactory;
    }

    @Override
    public DownloadedImage download(URI uri) {
        try {
            return restClient.get().uri(uri).exchange((request, response) -> {
                int status = response.getStatusCode().value();
                if (status != 200) {
                    throw new RepoImageException("이미지 응답이 200이 아님: HTTP " + status);
                }
                String contentType = typeOf(response.getHeaders());
                long length = response.getHeaders().getContentLength();
                if (length > MAX_BYTES) {
                    throw new RepoImageException("이미지가 " + MAX_BYTES + "바이트를 넘음: Content-Length " + length);
                }
                InputStream body = response.getBody();
                byte[] bytes = body.readNBytes(MAX_BYTES + 1);
                if (bytes.length > MAX_BYTES) {
                    throw new RepoImageException("이미지가 " + MAX_BYTES + "바이트를 넘어 읽기를 멈춤");
                }
                return new DownloadedImage(bytes, contentType);
            });
        } catch (RestClientException e) {
            throw new RepoImageException("이미지를 받지 못함", e);
        }
    }

    private static String typeOf(HttpHeaders headers) {
        MediaType type;
        try {
            type = headers.getContentType();
        } catch (InvalidMediaTypeException e) {
            throw new RepoImageException("읽을 수 없는 Content-Type", e);
        }
        if (type == null) {
            throw new RepoImageException("이미지 응답에 Content-Type이 없음");
        }
        String value = (type.getType() + "/" + type.getSubtype()).toLowerCase(Locale.ROOT);
        if (!ALLOWED_TYPES.contains(value)) {
            throw new RepoImageException("허용하지 않는 Content-Type: " + value);
        }
        return value;
    }
}
