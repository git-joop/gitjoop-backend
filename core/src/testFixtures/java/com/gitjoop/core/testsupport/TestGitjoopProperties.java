package com.gitjoop.core.testsupport;

import com.gitjoop.core.config.GitjoopProperties;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.stream.Stream;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.boot.context.properties.source.MapConfigurationPropertySource;

/**
 * 테스트에서 쓰는 설정값. 테스트 코드는 이 값을 글자로 다시 적지 않고 여기의 상수와 도우미를 쓴다 (TE-011).
 *
 * <ul>
 *   <li>{@code …_VALUE}: 값만 (예: {@link #PUBLIC_BASE_URL_VALUE}).</li>
 *   <li>값 상수 없는 이름: {@code key=value} 한 줄 (예: {@link #PUBLIC_BASE_URL}). {@code @SpringBootTest(properties = …)}·
 *       {@code @TestPropertySource}에 바로 쓸 수 있다.</li>
 *   <li>{@link #asMap}·{@link #asArgs}: {@code key=value} 목록을 키→값 표나 명령줄 인자({@code --key=value})로 바꾼다.</li>
 * </ul>
 */
public final class TestGitjoopProperties {

    /** 테스트 공개 주소(기준 주소). 테스트 코드에서 이 글자는 여기 한 곳에만 둔다 (TE-011). */
    public static final String PUBLIC_BASE_URL_VALUE = "https://gitjoop.test";

    public static final String OPERATOR_ADDRESS_VALUE = "operator@gitjoop.test";
    public static final String FROM_ADDRESS_VALUE = "hello@gitjoop.test";

    public static final String PUBLIC_BASE_URL = "gitjoop.public-base-url=" + PUBLIC_BASE_URL_VALUE;
    public static final String OPERATOR_ADDRESS = "gitjoop.mail.operator-address=" + OPERATOR_ADDRESS_VALUE;
    public static final String FROM_ADDRESS = "gitjoop.mail.from-address=" + FROM_ADDRESS_VALUE;

    /** 필수 값 3개. */
    private static final String[] REQUIRED = {PUBLIC_BASE_URL, OPERATOR_ADDRESS, FROM_ADDRESS};

    /**
     * 가짜 비밀값 (05-tickets.md §3.2). local이 아닌 프로필로 앱 전체를 띄우는 테스트는 {@link #required()}와 함께 넘긴다.
     * 비밀값을 검증하는 구현 티켓(BE-004·005·008·009·031)은 자기 키를 여기에 더한다. 앱 전체를 띄우는 테스트
     * ({@code GitjoopApplicationTest}·{@code RequiredPropertiesStartupTest}·인수 테스트 기본 클래스)는 {@link #secrets()}
     * 배열을 통째로 넘기므로, 배열에 더하기만 하면 그 테스트들은 고치지 않아도 새 값을 받는다 (TE-011).
     */
    public static final String RESEND_API_KEY = "gitjoop.secrets.resend-api-key=test-resend-key";

    public static final String GITHUB_TOKEN = "gitjoop.secrets.github-token=test-github-token";
    public static final String ANTHROPIC_API_KEY = "gitjoop.secrets.anthropic-api-key=test-anthropic-key";

    /** Resend 웹훅 비밀값({@code whsec_<base64>}, BE-009). 서명한 가짜 웹훅은 {@link #RESEND_WEBHOOK_SECRET_VALUE}로 만든다. */
    public static final String RESEND_WEBHOOK_SECRET_VALUE = "whsec_Z2l0am9vcC10ZXN0LXdlYmhvb2stc2VjcmV0LTAx";

    public static final String RESEND_WEBHOOK_SECRET =
            "gitjoop.secrets.resend-webhook-secret=" + RESEND_WEBHOOK_SECRET_VALUE;

    /** 운영자 알림 디스코드 웹훅 주소 (BE-031). 로그·예외에 이 값(특히 {@code discord.test})이 없는지 확인할 때 쓴다. */
    public static final String DISCORD_WEBHOOK_URL_VALUE = "https://discord.test/api/webhooks/1/test";

    public static final String DISCORD_WEBHOOK_URL = "gitjoop.secrets.discord-webhook-url=" + DISCORD_WEBHOOK_URL_VALUE;

    private static final String[] SECRETS = {
        RESEND_API_KEY, GITHUB_TOKEN, ANTHROPIC_API_KEY, RESEND_WEBHOOK_SECRET, DISCORD_WEBHOOK_URL
    };

    private TestGitjoopProperties() {}

    /** 필수 값 3개를 담은 새 배열. */
    public static String[] required() {
        return REQUIRED.clone();
    }

    /** 가짜 비밀값을 담은 새 배열. */
    public static String[] secrets() {
        return SECRETS.clone();
    }

    /** {@link #required()} 뒤에 {@link #secrets()}를 이은 새 배열. local이 아닌 프로필로 앱 전체를 띄울 때 넘기는 값. */
    public static String[] requiredAndSecrets() {
        return Stream.concat(Arrays.stream(REQUIRED), Arrays.stream(SECRETS)).toArray(String[]::new);
    }

    /**
     * {@link #required()}에 {@code properties}를 더해 묶은 {@link GitjoopProperties}. 앱과 같은 규칙으로 묶으므로 적지 않은 값은
     * 설정 기본값이다. 스프링 없이 단계를 만들거나 설정 하나만 바꾼 단계를 만들 때 쓴다 (BE-088). 값 검사는 하지 않는다.
     */
    public static GitjoopProperties bind(String... properties) {
        Map<String, String> values = asMap(Stream.concat(Arrays.stream(REQUIRED), Arrays.stream(properties))
                .toArray(String[]::new));
        return new Binder(new MapConfigurationPropertySource(values))
                .bind("gitjoop", GitjoopProperties.class)
                .get();
    }

    /**
     * {@code key=value} 목록을 넣은 순서대로 키→값 표로 바꾼다. 값에 {@code =}가 있어도 첫 {@code =}에서만 나눈다.
     * 같은 키가 두 번 나오면 실패한다(설정값이 합쳐지거나 덮이는 것을 모르고 넘기지 않도록). 돌려준 표는 고칠 수 있다.
     *
     * @throws IllegalArgumentException {@code =}가 없거나 키가 비었거나 같은 키가 두 번 나올 때
     */
    public static Map<String, String> asMap(String... properties) {
        Map<String, String> map = new LinkedHashMap<>();
        for (String property : properties) {
            int eq = property.indexOf('=');
            if (eq <= 0) {
                throw new IllegalArgumentException("key=value 형식이 아니다: " + property);
            }
            String key = property.substring(0, eq);
            if (map.putIfAbsent(key, property.substring(eq + 1)) != null) {
                throw new IllegalArgumentException("같은 키가 두 번 있다: " + key);
            }
        }
        return map;
    }

    /** {@code key=value} 목록을 명령줄 인자({@code --key=value})로 바꾼다. 형식 검사는 {@link #asMap}과 같다. */
    public static String[] asArgs(String... properties) {
        return asArgs(asMap(properties));
    }

    /** 키→값 표를 넣은 순서대로 명령줄 인자({@code --key=value})로 바꾼다. */
    public static String[] asArgs(Map<String, String> properties) {
        return properties.entrySet().stream()
                .map(e -> "--" + e.getKey() + "=" + e.getValue())
                .toArray(String[]::new);
    }
}
