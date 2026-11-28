package com.gitjoop.core.config;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.LocalTime;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

/**
 * 깃줍 설정값 (01-backend-setup.md §6.1). 키 접두어는 {@code gitjoop}.
 *
 * <p>필수 값({@code public-base-url}, {@code mail.operator-address}, {@code mail.from-address})이 빠지면
 * 시작할 때 검증에 실패해 앱이 뜨지 않는다 (§6.2).
 */
@Validated
@ConfigurationProperties("gitjoop")
public record GitjoopProperties(
        /** 공개 기준 주소. 메일 속 모든 링크의 기준 (F-009). 끝의 "/"는 붙이지 않는다. */
        @NotBlank String publicBaseUrl,
        @Valid @NotNull @DefaultValue Site site,
        @Valid @NotNull @DefaultValue Mail mail,
        @Valid @NotNull @DefaultValue Schedule schedule,
        @Valid @NotNull @DefaultValue Llm llm,
        @Valid @NotNull @DefaultValue Subscription subscription,
        @Valid @NotNull @DefaultValue Bounce bounce,
        @Valid @NotNull @DefaultValue Theme theme,
        @Valid @NotNull @DefaultValue Secrets secrets) {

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
            /** 보내는 주소 (필수). "깃줍 <hello@example.com>" 형식도 허용한다. */
            @NotBlank String fromAddress) {}

    /** 배치 시각. 모두 Asia/Seoul 기준 (DEC-11, F-014, F-025). */
    public record Schedule(
            @NotNull @DefaultValue("05:00") LocalTime collectAt,
            @NotNull @DefaultValue("07:50") LocalTime analyzeDeadline,
            @NotNull @DefaultValue("08:00") LocalTime sendAt) {}

    public record Llm(
            @NotBlank @DefaultValue("claude-opus-5-5") String model,
            @NotBlank @DefaultValue("low") String effort,
            /** 입력 단가 (100만 토큰당 USD). 기본값은 claude-opus-5-5 값. */
            @NotNull @PositiveOrZero @DefaultValue("4") BigDecimal inputPricePerMtok,
            /** 출력 단가 (100만 토큰당 USD). 기본값은 claude-opus-5-5 값. */
            @NotNull @PositiveOrZero @DefaultValue("20") BigDecimal outputPricePerMtok,
            /** 하루 비용 한도 (USD) (DEC-23, F-032). */
            @NotNull @PositiveOrZero @DefaultValue("5") BigDecimal dailyCostLimitUsd,
            /** AI 입력 글 최대 길이(문자 수). 값은 BE-005가 미리보기를 보고 다듬는다. */
            @Positive @DefaultValue("20000") int maxInputChars) {}

    public record Subscription(
            /** 인증 만료 (F-003). */
            @NotNull @DefaultValue("24h") Duration verificationTtl,
            /** 같은 주소로 하루에 보내는 인증 메일 수 (F-027, DEC-16). */
            @Positive @DefaultValue("3") int dailyVerificationMailLimit) {}

    public record Bounce(
            /** 일시 반송 연속 삭제 기준 (F-028, DEC-15). */
            @Positive @DefaultValue("3") int softBounceDeleteThreshold) {}

    public record Theme(
            /** 테마 파일 위치 (DEC-19). */
            @NotBlank @DefaultValue("classpath:theme/theme.yml") String location) {}

    /**
     * 비밀값 (01-backend-setup.md §6.2). 환경 변수로만 받는다.
     * 이 값을 쓰는 구현(BE-004, BE-005, BE-008, BE-009)이 생길 때 그 구현이 시작 시 검증한다.
     */
    public record Secrets(
            String githubToken,
            String anthropicApiKey,
            String resendApiKey,
            String resendWebhookSecret) {}
}
