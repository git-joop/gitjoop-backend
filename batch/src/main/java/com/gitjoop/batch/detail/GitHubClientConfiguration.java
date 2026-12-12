package com.gitjoop.batch.detail;

import com.gitjoop.core.config.GitjoopProperties;
import java.net.http.HttpClient;
import java.time.Duration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

@Configuration(proxyBeanMethods = false)
@Profile("!local")
public class GitHubClientConfiguration {

    public static final String BASE_URL = "https://api.github.com";
    static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(5);
    static final Duration READ_TIMEOUT = Duration.ofSeconds(20);

    @Bean
    public GitHubClient gitHubClient(GitjoopProperties properties, RestClient.Builder builder) {
        String token = requireToken(properties.secrets().githubToken());
        return new RestGitHubClient(builder.requestFactory(requestFactory()), BASE_URL, token);
    }

    public static JdkClientHttpRequestFactory requestFactory() {
        HttpClient httpClient = HttpClient.newBuilder()
                .connectTimeout(CONNECT_TIMEOUT)
                // 이름이 바뀐 레포는 GitHub가 301로 옮겨 준다.
                .followRedirects(HttpClient.Redirect.NORMAL)
                .build();
        JdkClientHttpRequestFactory requestFactory = new JdkClientHttpRequestFactory(httpClient);
        requestFactory.setReadTimeout(READ_TIMEOUT);
        return requestFactory;
    }

    public static String requireToken(String token) {
        if (token == null || token.isBlank()) {
            throw new IllegalStateException(
                    "GITHUB_TOKEN(gitjoop.secrets.github-token)이 비어 있어 GitHub 클라이언트를 만들 수 없습니다.");
        }
        return token;
    }
}
