package com.gitjoop.core.config;

import jakarta.validation.Valid;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalTime;
import org.hibernate.validator.constraints.time.DurationMin;
import org.jspecify.annotations.Nullable;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

@Validated
@ConfigurationProperties("gitjoop")
public record GitjoopProperties(
        @NotBlank @Pattern(regexp = PUBLIC_BASE_URL_PATTERN, message = "https://로 시작해야 합니다 (localhost·127.0.0.1만 http:// 허용)")
        String publicBaseUrl,

        @Valid @NotNull @DefaultValue Site site,
        @Valid @NotNull @DefaultValue Mail mail,
        @Valid @NotNull @DefaultValue Schedule schedule,
        @Valid @NotNull @DefaultValue Llm llm,
        @Valid @NotNull @DefaultValue Subscription subscription,
        @Valid @NotNull @DefaultValue Bounce bounce,
        @Valid @NotNull @DefaultValue Theme theme,
        @Valid @NotNull @DefaultValue Secrets secrets,
        @Valid @NotNull @DefaultValue Describe describe,
        @Valid @NotNull @DefaultValue Analyze analyze,
        @Valid @NotNull @DefaultValue Send send,
        @Valid @NotNull @DefaultValue RepoInfo repoInfo) {

    static final String PUBLIC_BASE_URL_PATTERN =
            "https://[^/\\s?#]+(/\\S*)?|http://(localhost|127\\.0\\.0\\.1)(:\\d+)?(/\\S*)?";

    static final String FROM_ADDRESS_PATTERN = "[^<>\\s@]+@[^<>\\s@]+|[^<>]*[^<>\\s]\\s*<[^<>\\s@]+@[^<>\\s@]+>";

    static final String NAVER_VERIFICATION_PATTERN = "[A-Za-z0-9_-]+";

    static final String EFFORT_PATTERN = "low|medium|high|xhigh|max";

    public GitjoopProperties {
        if (publicBaseUrl != null && publicBaseUrl.endsWith("/")) {
            publicBaseUrl = publicBaseUrl.substring(0, publicBaseUrl.length() - 1);
        }
    }

    public record Site(
            @NotBlank @DefaultValue("깃줍") String name,
            String contact,

            @NotBlank @DefaultValue("Resend(Plus Five Five, Inc.)")
            String mailProcessor,

            @Pattern(regexp = NAVER_VERIFICATION_PATTERN, message = "영문·숫자·-·_만 쓸 수 있습니다") @Nullable String naverVerification) {

        public Site {
            if (naverVerification != null && naverVerification.isBlank()) {
                naverVerification = null;
            }
        }
    }

    public record Mail(
            @DefaultValue("true") boolean previewMode,
            @NotBlank @Email String operatorAddress,

            @NotBlank @Pattern(regexp = FROM_ADDRESS_PATTERN, message = "'주소' 또는 '이름 <주소>' 형식이어야 합니다") String fromAddress) {}

    public record Schedule(
            @NotNull @DefaultValue("05:00") LocalTime collectAt,
            @NotNull @DefaultValue("07:50") LocalTime analyzeDeadline,
            @NotNull @DefaultValue("08:00") LocalTime sendAt) {}

    public record Llm(
            @NotBlank @DefaultValue("claude-opus-5-6") String model,
            @NotBlank @DefaultValue("claude-opus-4-8") String fallbackModel,

            @NotBlank @Pattern(regexp = EFFORT_PATTERN, message = "low·medium·high·xhigh·max 중 하나여야 합니다") @DefaultValue("high")
            String effort,

            @NotNull @PositiveOrZero @DefaultValue("4") BigDecimal inputPricePerMtok,
            @NotNull @PositiveOrZero @DefaultValue("20") BigDecimal outputPricePerMtok,
            @NotNull @PositiveOrZero @DefaultValue("5") BigDecimal fallbackInputPricePerMtok,
            @NotNull @PositiveOrZero @DefaultValue("25") BigDecimal fallbackOutputPricePerMtok,
            @NotNull @PositiveOrZero @DefaultValue("5") BigDecimal dailyCostLimitUsd,
            @Positive @DefaultValue("20000") int maxInputChars) {

        @AssertTrue(message = "주 모델(model)과 달라야 합니다")
        public boolean isFallbackModelDifferent() {
            return fallbackModel == null || !fallbackModel.strip().equals(model == null ? null : model.strip());
        }
    }

    public record Subscription(
            @NotNull @DurationMin(nanos = 1) @DefaultValue("24h")
            Duration verificationTtl,

            @Positive @DefaultValue("3") int dailyVerificationMailLimit) {}

    public record Bounce(@Positive @DefaultValue("3") int softBounceDeleteThreshold) {}

    public record Theme(
            @NotBlank @DefaultValue("classpath:theme/theme.yml")
            String location) {}

    public record Describe(@Nullable LocalDate since) {}

    public record Analyze(
            @DefaultValue("4") int concurrency,
            @DefaultValue("true") boolean deadlineEnabled,
            @NotNull @DefaultValue("10s") Duration cancelGrace) {}

    public record Send(
            @Positive @DefaultValue("5") int maxPerSecond,
            @PositiveOrZero @DefaultValue("3") int rateLimitRetries) {}

    public record RepoInfo(@Positive @DefaultValue("50") int batchSize) {}

    public record Secrets(
            String githubToken,
            String anthropicApiKey,
            String resendApiKey,
            String resendWebhookSecret,
            String discordWebhookUrl) {

        @Override
        public String toString() {
            return "Secrets[githubToken=" + mask(githubToken)
                    + ", anthropicApiKey=" + mask(anthropicApiKey)
                    + ", resendApiKey=" + mask(resendApiKey)
                    + ", resendWebhookSecret=" + mask(resendWebhookSecret)
                    + ", discordWebhookUrl=" + mask(discordWebhookUrl) + "]";
        }

        private static String mask(String value) {
            return value == null || value.isBlank() ? "(없음)" : "***";
        }
    }
}
