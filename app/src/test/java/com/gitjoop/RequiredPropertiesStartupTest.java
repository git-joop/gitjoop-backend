package com.gitjoop;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.gitjoop.core.testsupport.PostgresContainerConfiguration;
import com.gitjoop.core.testsupport.TestGitjoopProperties;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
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
                "--spring.datasource.password=" + POSTGRES.getPassword()));
        Arrays.stream(gitjoop).map(p -> "--" + p).forEach(args::add);
        // 기본 프로필은 실제 구현 빈이 비밀값을 검증하므로 가짜 비밀값을 함께 넣는다 (05-tickets.md §3.2)
        Arrays.stream(TestGitjoopProperties.SECRETS).map(p -> "--" + p).forEach(args::add);
        return args.toArray(String[]::new);
    }

    private static SpringApplicationBuilder app() {
        return new SpringApplicationBuilder(GitjoopApplication.class).web(WebApplicationType.NONE);
    }

    @Test
    void 필수_값이_모두_있으면_뜬다() {
        try (ConfigurableApplicationContext context = app().run(args(TestGitjoopProperties.REQUIRED))) {
            assertThat(context.isActive()).isTrue();
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"publicBaseUrl", "mail.operatorAddress", "mail.fromAddress"})
    void 필수_값이_빠지면_시작되지_않는다(String field) {
        String[] others = Arrays.stream(TestGitjoopProperties.REQUIRED)
                .filter(p -> !p.startsWith("gitjoop." + kebab(field) + "="))
                .toArray(String[]::new);
        assertThat(others).hasSize(2);

        assertThatThrownBy(() -> app().run(args(others)).close())
                .rootCause()
                .isInstanceOf(BindValidationException.class)
                .hasMessageContaining(field.substring(field.lastIndexOf('.') + 1) + "': rejected value [");
    }

    private static String kebab(String field) {
        return field.replaceAll("([A-Z])", "-$1").toLowerCase();
    }
}
