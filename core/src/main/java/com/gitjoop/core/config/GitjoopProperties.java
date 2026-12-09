package com.gitjoop.core.config;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.LocalTime;
import org.hibernate.validator.constraints.time.DurationMin;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

/**
 * 깃줍 설정값 (01-backend-setup.md §6.1). 키 접두어는 {@code gitjoop}.
 *
 * <p>필수 값({@code public-base-url}, {@code mail.operator-address}, {@code mail.from-address})이 빠지면
 * 시작할 때 검증에 실패해 앱이 뜨지 않는다 (§6.2). 값의 형식도 시작할 때 검사한다 (§6.1, BE-022).
 */
@Validated
@ConfigurationProperties("gitjoop")
public record GitjoopProperties(
        /**
         * 공개 기준 주소. 메일 속 모든 링크의 기준 (F-009). 끝의 "/"는 붙이지 않는다.
         * {@code https://}로 시작해야 하고, 호스트가 {@code localhost}·{@code 127.0.0.1}일 때만 {@code http://}를 허용한다(local 프로필용).
         */
        @NotBlank @Pattern(regexp = PUBLIC_BASE_URL_PATTERN, message = "https://로 시작해야 합니다 (localhost·127.0.0.1만 http:// 허용)")
        String publicBaseUrl,

        @Valid @NotNull @DefaultValue Site site,
        @Valid @NotNull @DefaultValue Mail mail,
        @Valid @NotNull @DefaultValue Schedule schedule,
        @Valid @NotNull @DefaultValue Llm llm,
        @Valid @NotNull @DefaultValue Subscription subscription,
        @Valid @NotNull @DefaultValue Bounce bounce,
        @Valid @NotNull @DefaultValue Theme theme,
        @Valid @NotNull @DefaultValue Secrets secrets) {

    /** {@code https://호스트[/경로]}, 또는 호스트가 localhost·127.0.0.1인 {@code http://호스트[:포트][/경로]}. */
    static final String PUBLIC_BASE_URL_PATTERN =
            "https://[^/\\s?#]+(/\\S*)?|http://(localhost|127\\.0\\.0\\.1)(:\\d+)?(/\\S*)?";

    /** {@code 주소} 또는 {@code 이름 <주소>}. */
    static final String FROM_ADDRESS_PATTERN = "[^<>\\s@]+@[^<>\\s@]+|[^<>]*[^<>\\s]\\s*<[^<>\\s@]+@[^<>\\s@]+>";

    /** Opus 5.5가 받는 effort 값 (01-backend-setup.md §6.1, 2026-11-30 확인). */
    static final String EFFORT_PATTERN = "low|medium|high|xhigh|max";

    public GitjoopProperties {
        if (publicBaseUrl != null && publicBaseUrl.endsWith("/")) {
            publicBaseUrl = publicBaseUrl.substring(0, publicBaseUrl.length() - 1);
        }
    }

    /** 사이트 표시 정보 (SiteView). 문의처는 OPEN-10 결정 전이라 비워 둘 수 있다. */
    public record Site(
            @NotBlank @DefaultValue("깃줍") String name,
            String contact,
            @NotBlank @DefaultValue("Resend, Inc.") String mailProcessor) {}

    public record Mail(
            /** 미리보기 모드. 기본 켜짐 (F-007, DEC-12). */
            @DefaultValue("true") boolean previewMode,
            /** 운영자 주소 1개 (필수). */
            @NotBlank @Email String operatorAddress,
            /** 보내는 주소 (필수). {@code 주소} 또는 {@code 이름 <주소>} 형식 (예: "깃줍 <hello@example.com>"). */
            @NotBlank @Pattern(regexp = FROM_ADDRESS_PATTERN, message = "'주소' 또는 '이름 <주소>' 형식이어야 합니다") String fromAddress) {}

    /** 배치 시각. 모두 Asia/Seoul 기준 (DEC-11, F-014, F-025). */
    public record Schedule(
            @NotNull @DefaultValue("05:00") LocalTime collectAt,
            @NotNull @DefaultValue("07:50") LocalTime analyzeDeadline,
            @NotNull @DefaultValue("08:00") LocalTime sendAt) {}

    public record Llm(
            @NotBlank @DefaultValue("claude-opus-5-5") String model,
            /** low·medium·high·xhigh·max 중 하나. 오타면 07시대 첫 AI 호출이 아니라 앱 시작에서 실패한다. */
            @NotBlank @Pattern(regexp = EFFORT_PATTERN, message = "low·medium·high·xhigh·max 중 하나여야 합니다") @DefaultValue("low")
            String effort,
            /** 입력 단가 (100만 토큰당 USD). 기본값은 claude-opus-5-5 값. */
            @NotNull @PositiveOrZero @DefaultValue("4") BigDecimal inputPricePerMtok,
            /** 출력 단가 (100만 토큰당 USD). 기본값은 claude-opus-5-5 값. */
            @NotNull @PositiveOrZero @DefaultValue("20") BigDecimal outputPricePerMtok,
            /** 하루 비용 한도 (USD) (DEC-23, F-032). */
            @NotNull @PositiveOrZero @DefaultValue("5") BigDecimal dailyCostLimitUsd,
            /** AI 입력 글 최대 길이(문자 수). 값은 BE-005가 미리보기를 보고 다듬는다. */
            @Positive @DefaultValue("20000") int maxInputChars) {}

    public record Subscription(
            /** 인증 만료 (F-003). 0보다 커야 한다. */
            @NotNull @DurationMin(nanos = 1) @DefaultValue("24h")
            Duration verificationTtl,
            /** 같은 주소로 하루에 보내는 인증 메일 수 (F-027, DEC-16). */
            @Positive @DefaultValue("3") int dailyVerificationMailLimit) {}

    public record Bounce(
            /** 일시 반송 연속 삭제 기준 (F-028, DEC-15). */
            @Positive @DefaultValue("3") int softBounceDeleteThreshold) {}

    public record Theme(
            /** 테마 파일 위치 (DEC-19). */
            @NotBlank @DefaultValue("classpath:theme/theme.yml")
            String location) {}

    /**
     * 비밀값 (01-backend-setup.md §6.2). 환경 변수로만 받는다.
     * 이 값을 쓰는 구현(BE-004, BE-005, BE-008, BE-009, BE-031)이 생길 때 그 구현이 시작 시 검증한다.
     *
     * <p>{@link #toString()}은 값 대신 설정 여부만({@code ***} / {@code (없음)}) 보여 준다 (§6.1, BE-022).
     * 비밀값을 더하면 {@code toString()}에도 더한다.
     */
    public record Secrets(
            String githubToken,
            String anthropicApiKey,
            String resendApiKey,
            String resendWebhookSecret,
            /** 운영자 알림 디스코드 웹훅 주소 (DEC-26, BE-031). 주소 안에 토큰이 있어 주소 자체가 비밀값이다. */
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
