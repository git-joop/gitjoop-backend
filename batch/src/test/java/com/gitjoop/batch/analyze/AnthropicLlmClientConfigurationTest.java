package com.gitjoop.batch.analyze;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.RETURNS_SELF;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.anthropic.client.AnthropicClient;
import com.anthropic.client.okhttp.AnthropicOkHttpClient;
import com.gitjoop.core.config.CoreConfiguration;
import com.gitjoop.core.testsupport.TestGitjoopProperties;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

/**
 * BE-023 수용 기준: 앱 컨텍스트를 닫으면 {@link AnthropicClient#close()}가 불린다.
 * 설정이 SDK 빌더({@link AnthropicOkHttpClient#builder()})로 만드는 클라이언트를 기록용 대역으로 바꿔 확인한다(외부 요청 없음).
 */
class AnthropicLlmClientConfigurationTest {

    final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withUserConfiguration(CoreConfiguration.class, AnthropicLlmClientConfiguration.class)
            .withPropertyValues(TestGitjoopProperties.required())
            .withPropertyValues(TestGitjoopProperties.secrets());

    @Test
    void 앱_컨텍스트를_닫으면_AnthropicClient를_닫는다() {
        AnthropicClient client = mock(AnthropicClient.class);
        AnthropicOkHttpClient.Builder builder = mock(AnthropicOkHttpClient.Builder.class, RETURNS_SELF);
        when(builder.build()).thenReturn(client);

        try (MockedStatic<AnthropicOkHttpClient> sdk = mockStatic(AnthropicOkHttpClient.class)) {
            sdk.when(AnthropicOkHttpClient::builder).thenReturn(builder);

            runner.run(context -> {
                assertThat(context).hasNotFailed();
                assertThat(context.getBean(AnthropicClient.class)).isSameAs(client);
                assertThat(context.getBean(LlmClient.class)).isInstanceOf(AnthropicLlmClient.class);
                verify(client, never()).close();
            });
        }

        // run이 끝나면 컨텍스트가 닫힌다
        verify(client).close();
        verify(builder).apiKey("test-anthropic-key");
        verify(builder).maxRetries(0);
        verify(builder).timeout(AnthropicLlmClientConfiguration.TIMEOUT);
    }
}
