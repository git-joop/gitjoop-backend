package com.gitjoop;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.gitjoop.core.testsupport.PostgresContainerConfiguration;
import com.gitjoop.core.testsupport.TestGitjoopProperties;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Stream;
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
 * local이 아닌 프로필이라 실제 외부 연동 빈이 만들어지므로 가짜 비밀값({@code SECRETS})도 넘긴다 (05-tickets.md §3.2).
 * 비밀값이 비면 그 값을 쓰는 실제 구현 빈이 만들어질 때 시작이 실패한다 (01-backend-setup.md §6.2).
 * DB는 살아 있게 두고(실패 원인이 DB가 아니도록) 실제 실행 클래스를 띄워 본다.
 */
@Testcontainers
class RequiredPropertiesStartupTest {

    @Container
    static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer(PostgresContainerConfiguration.IMAGE);

    private static String[] args(String... gitjoop) {
        List<String> args = new ArrayList<>(List.of(
                "--spring.datasource.url=" + POSTGRES.getJdbcUrl(),
                "--spring.datasource.username=" + POSTGRES.getUsername(),
                "--spring.datasource.password=" + POSTGRES.getPassword(),
                "--gitjoop.schedule.enabled=false")); // 스케줄러를 끈다: 실제 시각 tick·외부 요청 없음 (gitjoop-docs#58)
        Arrays.stream(gitjoop).map(p -> "--" + p).forEach(args::add);
        return args.toArray(String[]::new);
    }

    /**
     * 필수 값 + 가짜 비밀값. 기본 프로필은 실제 구현 빈이 비밀값을 검증하므로 함께 넣는다 (05-tickets.md §3.2).
     * 같은 키를 두 번 넘기면 값이 합쳐지므로, 비밀값 하나를 바꾸는 테스트는 이 배열에서 그 키를 빼고 넣는다.
     */
    private static String[] requiredAndSecrets() {
        return Stream.concat(Arrays.stream(TestGitjoopProperties.REQUIRED), Arrays.stream(TestGitjoopProperties.SECRETS))
                .toArray(String[]::new);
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

    @ParameterizedTest
    @ValueSource(strings = {"publicBaseUrl", "mail.operatorAddress", "mail.fromAddress"})
    void 필수_값이_빠지면_시작되지_않는다(String field) {
        String[] others = Arrays.stream(requiredAndSecrets())
                .filter(p -> !p.startsWith("gitjoop." + kebab(field) + "="))
                .toArray(String[]::new);
        assertThat(others).hasSize(requiredAndSecrets().length - 1);

        assertThatThrownBy(() -> app().run(args(others)).close())
                .rootCause()
                .isInstanceOf(BindValidationException.class)
                .hasMessageContaining(field.substring(field.lastIndexOf('.') + 1) + "': rejected value [");
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "   "})
    void GITHUB_TOKEN이_비면_시작되지_않는다(String token) {
        String[] args = Stream.concat(
                        Arrays.stream(requiredAndSecrets()).filter(p -> !p.equals(TestGitjoopProperties.GITHUB_TOKEN)),
                        Stream.of("gitjoop.secrets.github-token=" + token))
                .toArray(String[]::new);

        assertThatThrownBy(() -> app().run(args(args)).close())
                .rootCause()
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("GITHUB_TOKEN");
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "   "})
    void ANTHROPIC_API_KEY가_비면_시작되지_않는다(String key) {
        String[] args = Stream.concat(
                        Arrays.stream(requiredAndSecrets())
                                .filter(p -> !p.equals(TestGitjoopProperties.ANTHROPIC_API_KEY)),
                        Stream.of("gitjoop.secrets.anthropic-api-key=" + key))
                .toArray(String[]::new);

        assertThatThrownBy(() -> app().run(args(args)).close())
                .rootCause()
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("ANTHROPIC_API_KEY");
    }

    /** BE-009: local이 아닌 프로필에서 웹훅 비밀값이 비면 서명 검증 빈이 만들어질 때 실패해 앱이 뜨지 않는다. */
    @ParameterizedTest
    @ValueSource(strings = {"", "   "})
    void RESEND_WEBHOOK_SECRET이_비면_시작되지_않는다(String secret) {
        String[] args = Stream.concat(
                        Arrays.stream(requiredAndSecrets())
                                .filter(p -> !p.equals(TestGitjoopProperties.RESEND_WEBHOOK_SECRET)),
                        Stream.of("gitjoop.secrets.resend-webhook-secret=" + secret))
                .toArray(String[]::new);

        assertThatThrownBy(() -> app().run(args(args)).close())
                .rootCause()
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("RESEND_WEBHOOK_SECRET");
    }

    /** BE-031: local이 아닌 프로필에서 디스코드 웹훅 주소가 비었거나 https://가 아니면 알림 빈이 만들어질 때 실패해 앱이 뜨지 않는다. */
    @ParameterizedTest
    @ValueSource(strings = {"", "   ", "http://discord.test/api/webhooks/1/test"})
    void DISCORD_WEBHOOK_URL이_비었거나_http면_시작되지_않는다(String url) {
        String[] args = Stream.concat(
                        Arrays.stream(requiredAndSecrets())
                                .filter(p -> !p.equals(TestGitjoopProperties.DISCORD_WEBHOOK_URL)),
                        Stream.of("gitjoop.secrets.discord-webhook-url=" + url))
                .toArray(String[]::new);

        assertThatThrownBy(() -> app().run(args(args)).close())
                .rootCause()
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("DISCORD_WEBHOOK_URL")
                .hasMessageNotContaining("discord.test"); // 주소 자체는 비밀값이라 메시지에 넣지 않는다
    }

    private static String kebab(String field) {
        return field.replaceAll("([A-Z])", "-$1").toLowerCase();
    }
}
