package com.gitjoop.core.testsupport;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.boot.testcontainers.lifecycle.TestcontainersLifecycleApplicationContextInitializer;
import org.testcontainers.postgresql.PostgreSQLContainer;

/** TE-009 수용 기준: 설정이 다른 컨텍스트도 JVM에 하나인 같은 컨테이너를 쓰고, 컨텍스트가 닫혀도 컨테이너는 멈추지 않는다. */
class PostgresContainerConfigurationTest {

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withInitializer(new TestcontainersLifecycleApplicationContextInitializer())
            .withUserConfiguration(PostgresContainerConfiguration.class);

    @Test
    void 설정이_다른_컨텍스트도_같은_컨테이너를_받고_닫혀도_멈추지_않는다() {
        runner.withPropertyValues("test.context=first").run(context -> {
            assertThat(context.getBean(PostgreSQLContainer.class)).isSameAs(PostgresContainerConfiguration.CONTAINER);
            assertThat(PostgresContainerConfiguration.CONTAINER.isRunning()).isTrue();
        });
        assertThat(PostgresContainerConfiguration.CONTAINER.isRunning())
                .as("첫 컨텍스트가 닫힌 뒤")
                .isTrue();
        String firstId = PostgresContainerConfiguration.CONTAINER.getContainerId();

        runner.withPropertyValues("test.context=second").run(context -> {
            assertThat(context.getBean(PostgreSQLContainer.class)).isSameAs(PostgresContainerConfiguration.CONTAINER);
            assertThat(PostgresContainerConfiguration.CONTAINER.getContainerId())
                    .isEqualTo(firstId);
        });
        assertThat(PostgresContainerConfiguration.CONTAINER.isRunning())
                .as("둘째 컨텍스트가 닫힌 뒤")
                .isTrue();
    }
}
