package com.gitjoop.batch.detail;

import com.gitjoop.core.config.GitjoopProperties;
import java.net.http.HttpClient;
import java.time.Duration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

/**
 * 실제 {@link GitHubClient} 빈 (01-backend-setup.md §4.2, §6.2).
 * {@code local}이 아닌 프로필에서만 만들어지고, 만들어질 때 {@code GITHUB_TOKEN}을 검증한다.
 * 비어 있으면 앱이 시작되지 않는다. {@code local}은 {@link LocalGitHubClient}를 쓴다.
 */
@Configuration(proxyBeanMethods = false)
@Profile("!local")
public class GitHubClientConfiguration {

    static final String BASE_URL = "https://api.github.com";
    static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(5);
    static final Duration READ_TIMEOUT = Duration.ofSeconds(20);

    @Bean
    public GitHubClient gitHubClient(GitjoopProperties properties, RestClient.Builder builder) {
        String token = requireToken(properties.secrets().githubToken());
        HttpClient httpClient = HttpClient.newBuilder()
                .connectTimeout(CONNECT_TIMEOUT)
                .followRedirects(HttpClient.Redirect.NORMAL) // 이름이 바뀐 레포는 301로 옮겨 준다
                .build();
        JdkClientHttpRequestFactory requestFactory = new JdkClientHttpRequestFactory(httpClient);
        requestFactory.setReadTimeout(READ_TIMEOUT);
        return new RestGitHubClient(builder.requestFactory(requestFactory), BASE_URL, token);
    }

    /** 빈 문자열도 빠진 것으로 본다 (01-backend-setup.md §6.2). */
    static String requireToken(String token) {
        if (token == null || token.isBlank()) {
            throw new IllegalStateException(
                    "GITHUB_TOKEN(gitjoop.secrets.github-token)이 비어 있어 GitHub 클라이언트를 만들 수 없습니다.");
        }
        return token;
    }
}
