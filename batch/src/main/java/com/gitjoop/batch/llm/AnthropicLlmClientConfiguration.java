package com.gitjoop.batch.llm;

import com.anthropic.client.AnthropicClient;
import com.anthropic.client.okhttp.AnthropicOkHttpClient;
import com.gitjoop.core.config.GitjoopProperties;
import java.time.Duration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;

@Configuration(proxyBeanMethods = false)
@Profile("!local")
public class AnthropicLlmClientConfiguration {

    static final Duration TIMEOUT = Duration.ofMinutes(5);

    @Bean(destroyMethod = "close")
    public AnthropicClient anthropicClient(GitjoopProperties properties) {
        String apiKey = requireApiKey(properties.secrets().anthropicApiKey());
        return AnthropicOkHttpClient.builder()
                .apiKey(apiKey)
                .maxRetries(0)
                .timeout(TIMEOUT)
                .build();
    }

    @Bean
    public LlmClient llmClient(AnthropicClient anthropicClient, GitjoopProperties properties) {
        return new AnthropicLlmClient(
                anthropicClient,
                properties.llm().model(),
                properties.llm().fallbackModel(),
                properties.llm().effort());
    }

    static String requireApiKey(String apiKey) {
        if (apiKey == null || apiKey.isBlank()) {
            throw new IllegalStateException(
                    "ANTHROPIC_API_KEY(gitjoop.secrets.anthropic-api-key)가 비어 있어 Claude 클라이언트를 만들 수 없습니다.");
        }
        return apiKey;
    }
}
