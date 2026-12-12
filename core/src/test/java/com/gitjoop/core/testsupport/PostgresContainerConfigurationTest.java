package com.gitjoop.core.testsupport;

import static org.assertj.core.api.Assertions.assertThat;

import com.zaxxer.hikari.HikariDataSource;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.jdbc.autoconfigure.DataSourceAutoConfiguration;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.boot.testcontainers.lifecycle.TestcontainersLifecycleApplicationContextInitializer;
import org.springframework.boot.testcontainers.service.connection.ServiceConnectionAutoConfiguration;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.cache.ContextCacheUtils;
import org.testcontainers.postgresql.PostgreSQLContainer;

/**
 * TE-009 수용 기준: 설정이 다른 컨텍스트도 JVM에 하나인 같은 컨테이너를 쓰고, 컨텍스트가 닫혀도 컨테이너는 멈추지 않는다.
 * TE-019 수용 기준: 컨텍스트마다 Hikari 풀이 최대 5·최소 유휴 1이고, 컨텍스트 캐시가 모두 차도 컨테이너 접속 한도 안이다.
 */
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

    private final ApplicationContextRunner dataSourceRunner = runner.withConfiguration(
            AutoConfigurations.of(ServiceConnectionAutoConfiguration.class, DataSourceAutoConfiguration.class));

    @Test
    void 이_설정을_가져온_컨텍스트의_Hikari_풀은_최대_5_최소_유휴_1이다() {
        dataSourceRunner.run(context -> {
            HikariDataSource dataSource = context.getBean(HikariDataSource.class);
            assertThat(dataSource.getMaximumPoolSize()).isEqualTo(5);
            assertThat(dataSource.getMinimumIdle()).isEqualTo(1);
        });
    }

    @Test
    void 테스트_properties에_다른_Hikari_값을_줘도_최대_5_최소_유휴_1이다() {
        dataSourceRunner
                .withPropertyValues(
                        "spring.datasource.hikari.maximum-pool-size=20", "spring.datasource.hikari.minimum-idle=10")
                .run(context -> {
                    HikariDataSource dataSource = context.getBean(HikariDataSource.class);
                    assertThat(dataSource.getMaximumPoolSize()).isEqualTo(5);
                    assertThat(dataSource.getMinimumIdle()).isEqualTo(1);
                });
    }

    @Test
    void 컨텍스트_캐시가_모두_차도_컨테이너_접속_한도_안이다() {
        dataSourceRunner.run(context -> {
            JdbcTemplate jdbc = new JdbcTemplate(context.getBean(HikariDataSource.class));
            int maxConnections = Integer.parseInt(jdbc.queryForObject("SHOW max_connections", String.class));
            int superuserReserved =
                    Integer.parseInt(jdbc.queryForObject("SHOW superuser_reserved_connections", String.class));
            int maxPoolSize = context.getBean(HikariDataSource.class).getMaximumPoolSize();
            int maxCachedContexts = ContextCacheUtils.retrieveMaxCacheSize();

            assertThat(maxConnections).isEqualTo(200);
            assertThat(maxConnections - superuserReserved)
                    .as(
                            "max_connections %d − superuser_reserved_connections %d ≥ 컨텍스트 캐시 최대 %d개 × 최대 풀 %d",
                            maxConnections, superuserReserved, maxCachedContexts, maxPoolSize)
                    .isGreaterThanOrEqualTo(maxCachedContexts * maxPoolSize);
        });
    }

    @Test
    void 컨테이너의_Testcontainers_기본_시작_옵션은_그대로다() {
        dataSourceRunner.run(context -> {
            JdbcTemplate jdbc = new JdbcTemplate(context.getBean(HikariDataSource.class));
            assertThat(jdbc.queryForObject("SHOW fsync", String.class)).isEqualTo("off");
        });
    }
}
