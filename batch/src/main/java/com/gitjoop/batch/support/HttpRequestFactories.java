package com.gitjoop.batch.support;

import java.net.http.HttpClient;
import java.time.Duration;
import org.springframework.http.client.JdkClientHttpRequestFactory;

public final class HttpRequestFactories {

    private HttpRequestFactories() {}

    public static JdkClientHttpRequestFactory create(
            Duration connectTimeout, Duration readTimeout, HttpClient.Redirect redirect) {
        HttpClient httpClient = HttpClient.newBuilder()
                .connectTimeout(connectTimeout)
                .followRedirects(redirect)
                .build();
        JdkClientHttpRequestFactory requestFactory = new JdkClientHttpRequestFactory(httpClient);
        requestFactory.setReadTimeout(readTimeout);
        return requestFactory;
    }
}
