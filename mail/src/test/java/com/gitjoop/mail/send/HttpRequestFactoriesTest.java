package com.gitjoop.mail.send;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.http.HttpClient;
import java.time.Duration;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.springframework.http.client.ClientHttpRequestFactory;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.test.util.ReflectionTestUtils;

/** BE-089: mail의 요청 팩토리는 받은 시간 제한을 쓰고 리다이렉트를 따라가지 않는다(Resend도 같음). */
class HttpRequestFactoriesTest {

    @Test
    void 받은_시간_제한으로_만들고_리다이렉트를_따라가지_않는다() {
        ClientHttpRequestFactory factory = HttpRequestFactories.create(Duration.ofSeconds(3), Duration.ofSeconds(7));

        assertThat(factory).isInstanceOf(JdkClientHttpRequestFactory.class);
        HttpClient httpClient = (HttpClient) ReflectionTestUtils.getField(factory, "httpClient");
        assertThat(httpClient.connectTimeout()).isEqualTo(Optional.of(Duration.ofSeconds(3)));
        assertThat(httpClient.followRedirects()).isEqualTo(HttpClient.Redirect.NEVER);
        assertThat(ReflectionTestUtils.getField(factory, "readTimeout")).isEqualTo(Duration.ofSeconds(7));
    }

    @Test
    void Resend_요청은_리다이렉트를_따라가지_않는다() {
        HttpClient httpClient =
                (HttpClient) ReflectionTestUtils.getField(ResendMailSender.requestFactory(), "httpClient");

        assertThat(httpClient.followRedirects()).isEqualTo(HttpClient.Redirect.NEVER);
    }
}
