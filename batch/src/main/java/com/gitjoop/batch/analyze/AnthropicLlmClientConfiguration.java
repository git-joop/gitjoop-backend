package com.gitjoop.batch.analyze;

import com.anthropic.client.AnthropicClient;
import com.anthropic.client.okhttp.AnthropicOkHttpClient;
import com.gitjoop.core.config.GitjoopProperties;
import java.time.Duration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;

/**
 * 실제 {@link LlmClient} 빈 (01-backend-setup.md §5.1, §6.2).
 * {@code local}이 아닌 프로필에서만 만들어지고, 만들어질 때 {@code ANTHROPIC_API_KEY}를 검증한다.
 * 비어 있으면 앱이 시작되지 않는다. {@code local}은 {@link LocalLlmClient}를 쓴다.
 */
@Configuration(proxyBeanMethods = false)
@Profile("!local")
public class AnthropicLlmClientConfiguration {

    /** 요청 1개 타임아웃. 07:50 마감은 {@link LlmAnalyzeStep}이 따로 지킨다. */
    static final Duration TIMEOUT = Duration.ofMinutes(5);

    @Bean
    public LlmClient llmClient(GitjoopProperties properties) {
        String apiKey = requireApiKey(properties.secrets().anthropicApiKey());
        AnthropicClient client = AnthropicOkHttpClient.builder()
                .apiKey(apiKey)
                .maxRetries(0) // 재요청 없음 (F-024)
                .timeout(TIMEOUT)
                .build();
        return new AnthropicLlmClient(client, properties.llm().model(), properties.llm().effort());
    }

    /** 빈 문자열도 빠진 것으로 본다 (01-backend-setup.md §6.2). */
    static String requireApiKey(String apiKey) {
        if (apiKey == null || apiKey.isBlank()) {
            throw new IllegalStateException(
                    "ANTHROPIC_API_KEY(gitjoop.secrets.anthropic-api-key)가 비어 있어 Claude 클라이언트를 만들 수 없습니다.");
        }
        return apiKey;
    }
}
