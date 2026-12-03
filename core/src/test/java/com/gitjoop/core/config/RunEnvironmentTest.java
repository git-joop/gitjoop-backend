package com.gitjoop.core.config;

import static org.assertj.core.api.Assertions.assertThat;

import com.gitjoop.core.testsupport.TestGitjoopProperties;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.autoconfigure.context.ConfigurationPropertiesAutoConfiguration;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.boot.validation.autoconfigure.ValidationAutoConfiguration;
import org.springframework.mock.env.MockEnvironment;

/** BE-035 수용 기준: 프로필 {@code dev} → 개발, {@code local} → 로컬, 없음 → 운영. 라벨은 "개발"/"로컬"/"운영". */
class RunEnvironmentTest {

    @ParameterizedTest
    @CsvSource({
            "'', PRODUCTION",
            "dev, DEVELOPMENT",
            "local, LOCAL",
            "'dev,local', DEVELOPMENT", // 둘 다 켜져 있으면 dev가 앞선다
            "'local,dev', DEVELOPMENT",
            "other, PRODUCTION"})
    void 켜진_프로필로_실행_환경을_정한다(String profiles, RunEnvironment expected) {
        MockEnvironment environment = new MockEnvironment();
        if (!profiles.isEmpty()) {
            environment.setActiveProfiles(profiles.split(","));
        }
        assertThat(RunEnvironment.of(environment)).isEqualTo(expected);
    }

    @Test
    void 라벨() {
        assertThat(RunEnvironment.PRODUCTION.label()).isEqualTo("운영");
        assertThat(RunEnvironment.DEVELOPMENT.label()).isEqualTo("개발");
        assertThat(RunEnvironment.LOCAL.label()).isEqualTo("로컬");
    }

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(
                    ConfigurationPropertiesAutoConfiguration.class, ValidationAutoConfiguration.class))
            .withUserConfiguration(CoreConfiguration.class)
            .withPropertyValues(TestGitjoopProperties.REQUIRED);

    @ParameterizedTest
    @CsvSource({"'', PRODUCTION", "dev, DEVELOPMENT", "local, LOCAL"})
    void RunEnvironment_빈은_켜진_프로필을_따른다(String profiles, RunEnvironment expected) {
        runner.withPropertyValues("spring.profiles.active=" + profiles).run(context -> {
            assertThat(context).hasNotFailed();
            assertThat(context.getBean(RunEnvironment.class)).isEqualTo(expected);
        });
    }
}
