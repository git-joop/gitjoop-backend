package com.gitjoop.batch.support;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.http.HttpClient;
import java.time.Duration;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.test.util.ReflectionTestUtils;

/** BE-089: 요청 팩토리는 받은 시간 제한·리다이렉트 정책을 그대로 쓰고, GitHub API는 연결 5초·응답 20초·리다이렉트 따라감이다. */
class HttpRequestFactoriesTest {

    static HttpClient httpClient(JdkClientHttpRequestFactory factory) {
        return (HttpClient) ReflectionTestUtils.getField(factory, "httpClient");
    }

    static Object readTimeout(JdkClientHttpRequestFactory factory) {
        return ReflectionTestUtils.getField(factory, "readTimeout");
    }

    @Test
    void 받은_값으로_요청_팩토리를_만든다() {
        JdkClientHttpRequestFactory factory =
                HttpRequestFactories.create(Duration.ofSeconds(3), Duration.ofSeconds(7), HttpClient.Redirect.NEVER);

        assertThat(httpClient(factory).connectTimeout()).isEqualTo(Optional.of(Duration.ofSeconds(3)));
        assertThat(httpClient(factory).followRedirects()).isEqualTo(HttpClient.Redirect.NEVER);
        assertThat(readTimeout(factory)).isEqualTo(Duration.ofSeconds(7));
    }

    @Test
    void GitHub_API는_연결_5초_응답_20초이고_리다이렉트를_따라간다() {
        JdkClientHttpRequestFactory factory = GitHubApi.requestFactory();

        assertThat(httpClient(factory).connectTimeout()).isEqualTo(Optional.of(Duration.ofSeconds(5)));
        assertThat(httpClient(factory).followRedirects()).isEqualTo(HttpClient.Redirect.NORMAL);
        assertThat(readTimeout(factory)).isEqualTo(Duration.ofSeconds(20));
    }
}
