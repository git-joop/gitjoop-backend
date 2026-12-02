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
 *
 * <p>컨테이너는 JVM(= 모듈 하나의 테스트 실행)에 하나다 (TE-009). 설정이 다른 Spring 컨텍스트도 모두 같은
 * {@link #CONTAINER}를 빈으로 받고, 처음 쓰는 컨텍스트가 시작한다. 컨텍스트가 닫혀도 멈추지 않으며,
 * JVM이 끝나면 Testcontainers(Ryuk)가 지운다. 그래서 컨텍스트끼리 DB를 함께 쓴다:
 * 데이터를 남기는 테스트는 {@code @BeforeEach}에서 {@link DatabaseCleaner}로 표를 비운다.
 */
@TestConfiguration(proxyBeanMethods = false)
public class PostgresContainerConfiguration {

    public static final String IMAGE = "postgres:18";

    /** JVM에 하나인 컨테이너. 시작은 Spring이 빈을 만들 때 한다({@code start()}는 이미 떠 있으면 아무것도 안 함). */
    static final PostgreSQLContainer CONTAINER = new SharedPostgreSQLContainer();

    @Bean
    @ServiceConnection
    public PostgreSQLContainer postgresContainer() {
        return CONTAINER;
    }

    /**
     * 컨텍스트가 닫힐 때 Spring이 부르는 {@code close()}/{@code stop()}을 무시한다.
     * 멈추면 아직 캐시에 남은 다른 컨텍스트가 DB를 잃는다. 정리는 Ryuk가 JVM 종료 때 한다.
     */
    private static final class SharedPostgreSQLContainer extends PostgreSQLContainer {

        SharedPostgreSQLContainer() {
            super(PostgresContainerConfiguration.IMAGE); // 그냥 IMAGE는 부모 클래스의 "postgres"를 가리킨다
        }

        @Override
        public void stop() {
            // JVM 종료 때 Ryuk가 지운다
        }

        @Override
        public void close() {
            // JVM 종료 때 Ryuk가 지운다
        }
    }
}
