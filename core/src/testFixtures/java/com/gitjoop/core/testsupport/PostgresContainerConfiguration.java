package com.gitjoop.core.testsupport;

import com.zaxxer.hikari.HikariDataSource;
import java.util.ArrayList;
import java.util.List;
import org.springframework.beans.factory.config.BeanPostProcessor;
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
 *
 * <p>접속 수 상한 (TE-019, 01-backend-setup.md §7): 이 설정을 가져온 컨텍스트마다 Hikari 풀을 최대
 * {@value #MAXIMUM_POOL_SIZE}, 최소 유휴 {@value #MINIMUM_IDLE}로 고정하고, 컨테이너는 {@code max_connections}
 * {@value #MAX_CONNECTIONS}로 띄운다. 컨텍스트 캐시(최대 32개)가 모두 차도 32 × 5 = 160개라 한도에 걸리지 않는다.
 */
@TestConfiguration(proxyBeanMethods = false)
public class PostgresContainerConfiguration {

    public static final String IMAGE = "postgres:18";

    public static final int MAXIMUM_POOL_SIZE = 5;

    public static final int MINIMUM_IDLE = 1;

    public static final int MAX_CONNECTIONS = 200;

    /** JVM에 하나인 컨테이너. 시작은 Spring이 빈을 만들 때 한다({@code start()}는 이미 떠 있으면 아무것도 안 함). */
    static final PostgreSQLContainer CONTAINER = new SharedPostgreSQLContainer();

    @Bean
    @ServiceConnection
    public PostgreSQLContainer postgresContainer() {
        return CONTAINER;
    }

    /**
     * 테스트 {@code properties}에 다른 Hikari 값을 줘도 덮어쓴다. 풀은 첫 접속 때 만들어지므로 초기화 전에 바꾸면 된다.
     */
    @Bean
    public static BeanPostProcessor testHikariPoolLimit() {
        return new BeanPostProcessor() {
            @Override
            public Object postProcessBeforeInitialization(Object bean, String beanName) {
                if (bean instanceof HikariDataSource dataSource) {
                    dataSource.setMaximumPoolSize(MAXIMUM_POOL_SIZE);
                    dataSource.setMinimumIdle(MINIMUM_IDLE);
                }
                return bean;
            }
        };
    }

    /**
     * 컨텍스트가 닫힐 때 Spring이 부르는 {@code close()}/{@code stop()}을 무시한다.
     * 멈추면 아직 캐시에 남은 다른 컨텍스트가 DB를 잃는다. 정리는 Ryuk가 JVM 종료 때 한다.
     */
    private static final class SharedPostgreSQLContainer extends PostgreSQLContainer {

        SharedPostgreSQLContainer() {
            super(PostgresContainerConfiguration.IMAGE); // 그냥 IMAGE는 부모 클래스의 "postgres"를 가리킨다
            List<String> command = new ArrayList<>(List.of(getCommandParts()));
            command.add("-c");
            command.add("max_connections=" + MAX_CONNECTIONS);
            setCommand(command.toArray(String[]::new));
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
