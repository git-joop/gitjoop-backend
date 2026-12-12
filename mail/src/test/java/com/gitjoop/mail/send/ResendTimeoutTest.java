package com.gitjoop.mail.send;

import static org.assertj.core.api.Assertions.assertThat;

import com.gitjoop.core.config.CoreConfiguration;
import com.gitjoop.core.testsupport.TestGitjoopProperties;
import java.net.http.HttpClient;
import java.time.Duration;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.http.client.ClientHttpRequestFactory;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.client.RestClient;

/** 수용 기준: Resend RestClient의 연결 타임아웃은 5초, 응답 타임아웃은 30초다 (요청 팩토리 설정값 확인). */
class ResendTimeoutTest {

    private static void assertResendTimeouts(ClientHttpRequestFactory factory) {
        assertThat(factory).isInstanceOf(JdkClientHttpRequestFactory.class);
        HttpClient httpClient = (HttpClient) ReflectionTestUtils.getField(factory, "httpClient");
        assertThat(httpClient.connectTimeout()).isEqualTo(Optional.of(Duration.ofSeconds(5)));
        assertThat(ReflectionTestUtils.getField(factory, "readTimeout")).isEqualTo(Duration.ofSeconds(30));
    }

    @Test
    void 요청_팩토리는_연결_5초_응답_30초다() {
        assertResendTimeouts(ResendMailSender.requestFactory());
    }

    @Test
    void 설정으로_만든_Resend_빈이_그_요청_팩토리를_쓰고_받은_빌더는_바꾸지_않는다() {
        RestClient.Builder shared = RestClient.builder();
        new ApplicationContextRunner()
                .withUserConfiguration(CoreConfiguration.class, MailSendConfiguration.class)
                .withBean(RestClient.Builder.class, () -> shared)
                .withPropertyValues(TestGitjoopProperties.required())
                .withPropertyValues("gitjoop.secrets.resend-api-key=re_test")
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    ResendMailSender sender = context.getBean(ResendMailSender.class);
                    RestClient client = (RestClient) ReflectionTestUtils.getField(sender, "client");
                    assertResendTimeouts(
                            (ClientHttpRequestFactory) ReflectionTestUtils.getField(client, "clientRequestFactory"));

                    // 다른 외부 호출(BE-002/004)이 쓰는 빌더에는 Resend 타임아웃을 넣지 않는다
                    RestClient other = shared.build();
                    assertThat(ReflectionTestUtils.getField(other, "clientRequestFactory"))
                            .isNotSameAs(ReflectionTestUtils.getField(client, "clientRequestFactory"));
                });
    }
}
