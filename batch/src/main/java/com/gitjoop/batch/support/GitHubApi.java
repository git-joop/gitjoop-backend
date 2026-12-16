package com.gitjoop.batch.support;

import java.net.http.HttpClient;
import java.time.Duration;
import org.springframework.http.client.JdkClientHttpRequestFactory;

public final class GitHubApi {

    public static final String BASE_URL = "https://api.github.com";
    static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(5);
    static final Duration READ_TIMEOUT = Duration.ofSeconds(20);

    private GitHubApi() {}

    public static JdkClientHttpRequestFactory requestFactory() {
        // 이름이 바뀐 레포는 GitHub가 301로 옮겨 준다.
        return HttpRequestFactories.create(CONNECT_TIMEOUT, READ_TIMEOUT, HttpClient.Redirect.NORMAL);
    }

    public static String requireToken(String token) {
        if (token == null || token.isBlank()) {
            throw new IllegalStateException(
                    "GITHUB_TOKEN(gitjoop.secrets.github-token)이 비어 있어 GitHub 클라이언트를 만들 수 없습니다.");
        }
        return token;
    }
}
