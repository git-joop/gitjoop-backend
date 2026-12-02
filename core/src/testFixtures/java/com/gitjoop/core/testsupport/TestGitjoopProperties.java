package com.gitjoop.core.testsupport;

/** 테스트에서 쓰는 필수 설정값. */
public final class TestGitjoopProperties {

    public static final String PUBLIC_BASE_URL = "gitjoop.public-base-url=https://gitjoop.test";
    public static final String OPERATOR_ADDRESS = "gitjoop.mail.operator-address=operator@gitjoop.test";
    public static final String FROM_ADDRESS = "gitjoop.mail.from-address=hello@gitjoop.test";

    /** 필수 값 3개. */
    public static final String[] REQUIRED = {PUBLIC_BASE_URL, OPERATOR_ADDRESS, FROM_ADDRESS};

    /**
     * 가짜 비밀값 (05-tickets.md §3.2). local이 아닌 프로필로 앱 전체를 띄우는 테스트는 {@link #REQUIRED}와 함께 넘긴다.
     * 비밀값을 검증하는 구현 티켓(BE-004·005·008·009·031)은 자기 키를 여기에 더한다.
     */
    public static final String RESEND_API_KEY = "gitjoop.secrets.resend-api-key=test-resend-key";
    public static final String GITHUB_TOKEN = "gitjoop.secrets.github-token=test-github-token";
    public static final String ANTHROPIC_API_KEY = "gitjoop.secrets.anthropic-api-key=test-anthropic-key";

    /** Resend 웹훅 비밀값({@code whsec_<base64>}, BE-009). 서명한 가짜 웹훅은 {@link #RESEND_WEBHOOK_SECRET_VALUE}로 만든다. */
    public static final String RESEND_WEBHOOK_SECRET_VALUE = "whsec_Z2l0am9vcC10ZXN0LXdlYmhvb2stc2VjcmV0LTAx";
    public static final String RESEND_WEBHOOK_SECRET = "gitjoop.secrets.resend-webhook-secret=" + RESEND_WEBHOOK_SECRET_VALUE;

    /** 운영자 알림 디스코드 웹훅 주소 (BE-031). 로그·예외에 이 값(특히 {@code discord.test})이 없는지 확인할 때 쓴다. */
    public static final String DISCORD_WEBHOOK_URL_VALUE = "https://discord.test/api/webhooks/1/test";
    public static final String DISCORD_WEBHOOK_URL = "gitjoop.secrets.discord-webhook-url=" + DISCORD_WEBHOOK_URL_VALUE;

    public static final String[] SECRETS = {RESEND_API_KEY, GITHUB_TOKEN, ANTHROPIC_API_KEY, RESEND_WEBHOOK_SECRET,
            DISCORD_WEBHOOK_URL};

    private TestGitjoopProperties() {}
}
