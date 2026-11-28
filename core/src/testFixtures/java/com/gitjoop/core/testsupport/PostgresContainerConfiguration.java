package com.gitjoop.core.testsupport;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.testcontainers.postgresql.PostgreSQLContainer;

/**
 * DB 테스트 기본 설정: Testcontainers {@code postgres:18} (01-backend-setup.md §7).
 * 접속 정보는 {@link ServiceConnection}이 넘긴다. Flyway 마이그레이션이 적용된 DB로 테스트한다.
 *
 * <pre>
 * &#64;DataJpaTest
 * &#64;AutoConfigureTestDatabase(replace = Replace.NONE)
 * &#64;Import(PostgresContainerConfiguration.class)
 * </pre>
 * 다른 모듈은 {@code testImplementation(testFixtures(project(":core")))}로 쓴다.
 */
@TestConfiguration(proxyBeanMethods = false)
public class PostgresContainerConfiguration {

    public static final String IMAGE = "postgres:18";

    @Bean
    @ServiceConnection
    public PostgreSQLContainer postgresContainer() {
        return new PostgreSQLContainer(IMAGE);
    }
}
