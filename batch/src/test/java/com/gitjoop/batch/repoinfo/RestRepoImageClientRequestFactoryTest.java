package com.gitjoop.batch.repoinfo;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.http.HttpClient;
import java.time.Duration;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.test.util.ReflectionTestUtils;

/** BE-089: 레포 이미지 내려받기 요청 팩토리는 연결 5초·응답 20초이고 리다이렉트를 따라가지 않는다. */
class RestRepoImageClientRequestFactoryTest {

    @Test
    void 연결_5초_응답_20초이고_리다이렉트를_따라가지_않는다() {
        JdkClientHttpRequestFactory factory = RestRepoImageClient.requestFactory();
        HttpClient httpClient = (HttpClient) ReflectionTestUtils.getField(factory, "httpClient");

        assertThat(httpClient.connectTimeout()).isEqualTo(Optional.of(Duration.ofSeconds(5)));
        assertThat(httpClient.followRedirects()).isEqualTo(HttpClient.Redirect.NEVER);
        assertThat(ReflectionTestUtils.getField(factory, "readTimeout")).isEqualTo(Duration.ofSeconds(20));
    }
}
