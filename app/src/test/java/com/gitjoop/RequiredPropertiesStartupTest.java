package com.gitjoop;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.gitjoop.core.config.GitjoopProperties;
import com.gitjoop.core.testsupport.PostgresContainerConfiguration;
import com.gitjoop.core.testsupport.TestGitjoopProperties;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.context.properties.bind.validation.BindValidationException;
import org.springframework.context.ConfigurableApplicationContext;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

/**
 * 수용 기준: 필수 설정값(public-base-url, 운영자 주소, 보내는 주소)이 빠지면 앱이 시작되지 않는다.
 * local이 아닌 프로필이라 실제 외부 연동 빈이 만들어지므로 가짜 비밀값({@code SECRETS})도 넘긴다 (05-tickets.md).
 * 비밀값이 비면 그 값을 쓰는 실제 구현 빈이 만들어질 때 시작이 실패한다 (01-backend-setup.md §6.2).
 * DB는 살아 있게 두고(실패 원인이 DB가 아니도록) 실제 실행 클래스를 띄워 본다.
 */
@Testcontainers
class RequiredPropertiesStartupTest {

    @Container
    static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer(PostgresContainerConfiguration.IMAGE);

    private static String[] args(Map<String, String> gitjoop) {
        List<String> args = new ArrayList<>(List.of(
                "--spring.datasource.url=" + POSTGRES.getJdbcUrl(),
                "--spring.datasource.username=" + POSTGRES.getUsername(),
                "--spring.datasource.password=" + POSTGRES.getPassword(),
                "--gitjoop.schedule.enabled=false")); // 스케줄러를 끈다: 실제 시각 tick·외부 요청 없음 (gitjoop-docs#58)
        args.addAll(List.of(TestGitjoopProperties.asArgs(gitjoop)));
        return args.toArray(String[]::new);
    }

    /**
     * 필수 값 + 가짜 비밀값(키→값). 기본 프로필은 실제 구현 빈이 비밀값을 검증하므로 함께 넣는다 (05-tickets.md).
     * {@code SECRETS} 배열을 통째로 쓰므로 비밀값이 더해져도 이 테스트는 고치지 않는다 (TE-011).
     * 같은 키를 두 번 넘기면 값이 합쳐지므로, 값 하나를 바꾸는 테스트는 이 표에서 그 키의 값을 바꿔 넣는다({@link #with}).
     */
    private static Map<String, String> requiredAndSecrets() {
        return TestGitjoopProperties.asMap(TestGitjoopProperties.requiredAndSecrets());
    }

    /** {@link #requiredAndSecrets()}에서 {@code property}({@code key=value})의 키만 {@code value}로 바꾼 표. */
    private static Map<String, String> with(String property, String value) {
        Map<String, String> properties = requiredAndSecrets();
        String key = TestGitjoopProperties.asMap(property).keySet().iterator().next();
        assertThat(properties).containsKey(key);
        properties.put(key, value);
        return properties;
    }

    private static SpringApplicationBuilder app() {
        return new SpringApplicationBuilder(GitjoopApplication.class).web(WebApplicationType.NONE);
    }

    @Test
    void 필수_값이_모두_있으면_뜬다() {
        try (ConfigurableApplicationContext context = app().run(args(requiredAndSecrets()))) {
            assertThat(context.isActive()).isTrue();
        }
    }

    @Test
    void 필수_값과_가짜_비밀값을_모두_받는다() {
        try (ConfigurableApplicationContext context = app().run(args(requiredAndSecrets()))) {
            requiredAndSecrets()
                    .forEach((key, value) -> assertThat(context.getEnvironment().getProperty(key))
                            .as(key)
                            .isEqualTo(value));
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"publicBaseUrl", "mail.operatorAddress", "mail.fromAddress"})
    void 필수_값이_빠지면_시작되지_않는다(String field) {
        Map<String, String> others = requiredAndSecrets();
        assertThat(others.remove("gitjoop." + kebab(field))).as("뺀 필수 값").isNotNull();
        assertThat(others).hasSize(requiredAndSecrets().size() - 1);

        assertThatThrownBy(() -> app().run(args(others)).close())
                .rootCause()
                .isInstanceOf(BindValidationException.class)
                .hasMessageContaining(field.substring(field.lastIndexOf('.') + 1) + "': rejected value [");
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "   "})
    void GITHUB_TOKEN이_비면_시작되지_않는다(String token) {
        Map<String, String> args = with(TestGitjoopProperties.GITHUB_TOKEN, token);

        assertThatThrownBy(() -> app().run(args(args)).close())
                .rootCause()
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("GITHUB_TOKEN");
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "   "})
    void ANTHROPIC_API_KEY가_비면_시작되지_않는다(String key) {
        Map<String, String> args = with(TestGitjoopProperties.ANTHROPIC_API_KEY, key);

        assertThatThrownBy(() -> app().run(args(args)).close())
                .rootCause()
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("ANTHROPIC_API_KEY");
    }

    /** BE-009: local이 아닌 프로필에서 웹훅 비밀값이 비면 서명 검증 빈이 만들어질 때 실패해 앱이 뜨지 않는다. */
    @ParameterizedTest
    @ValueSource(strings = {"", "   "})
    void RESEND_WEBHOOK_SECRET이_비면_시작되지_않는다(String secret) {
        Map<String, String> args = with(TestGitjoopProperties.RESEND_WEBHOOK_SECRET, secret);

        assertThatThrownBy(() -> app().run(args(args)).close())
                .rootCause()
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("RESEND_WEBHOOK_SECRET");
    }

    /** BE-031: local이 아닌 프로필에서 디스코드 웹훅 주소가 비었거나 https://가 아니면 알림 빈이 만들어질 때 실패해 앱이 뜨지 않는다. */
    @ParameterizedTest
    @ValueSource(strings = {"", "   ", "http://discord.test/api/webhooks/1/test"})
    void DISCORD_WEBHOOK_URL이_비었거나_http면_시작되지_않는다(String url) {
        Map<String, String> args = with(TestGitjoopProperties.DISCORD_WEBHOOK_URL, url);

        assertThatThrownBy(() -> app().run(args(args)).close())
                .rootCause()
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("DISCORD_WEBHOOK_URL")
                .hasMessageNotContaining("discord.test"); // 주소 자체는 비밀값이라 메시지에 넣지 않는다
    }

    /** BE-155: 환경 변수 이름으로 넘겨 application.yml의 연결까지 본다. */
    @ParameterizedTest(name = "[{0}]")
    @ValueSource(strings = {"", "   ", "test-Naver_09"})
    void 네이버_확인_값이_비었거나_허용한_글자면_뜬다(String value) {
        Map<String, String> args = requiredAndSecrets();
        args.put("GITJOOP_NAVER_SITE_VERIFICATION", value);

        try (ConfigurableApplicationContext context = app().run(args(args))) {
            assertThat(context.getBean(GitjoopProperties.class).site().naverVerification())
                    .isEqualTo(value.isBlank() ? null : value);
        }
    }

    /** BE-155 */
    @Test
    void 네이버_확인_값에_허용하지_않은_글자가_있으면_시작되지_않는다() {
        Map<String, String> args = requiredAndSecrets();
        args.put("GITJOOP_NAVER_SITE_VERIFICATION", "test<value>");

        assertThatThrownBy(() -> app().run(args(args)).close())
                .rootCause()
                .isInstanceOf(BindValidationException.class)
                .hasMessageContaining("naverVerification': rejected value [");
    }

    private static String kebab(String field) {
        return field.replaceAll("([A-Z])", "-$1").toLowerCase(Locale.ROOT);
    }
}
