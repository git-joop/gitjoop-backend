package com.gitjoop.acceptance.support;

import com.gitjoop.core.testsupport.PostgresContainerConfiguration;
import com.gitjoop.core.testsupport.TestGitjoopProperties;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;

/**
 * 인수 테스트 기본 클래스 (TE-001). 상속하면:
 *
 * <ul>
 *   <li>앱 전체({@code GitjoopApplication})를 기본 프로필로 띄운다. DB는 Testcontainers {@code postgres:18}이고 Flyway가 적용된다.
 *       모든 인수 테스트가 같은 설정이라 앱과 컨테이너는 한 번만 뜬다(Spring 테스트 컨텍스트 캐시).</li>
 *   <li>필수 설정값 {@link TestGitjoopProperties#REQUIRED}와 테스트용 비밀값 {@link TestGitjoopProperties#SECRETS}를 넘긴다
 *       (05-tickets.md §3.2).</li>
 *   <li>스케줄러를 끈다({@code gitjoop.schedule.enabled=false}). 하루 배치는 단계나 {@code DailyBatchRunner}를 직접 부른다.</li>
 *   <li>테스트마다 DB를 비우고, 시계를 {@link MutableClock#DEFAULT_START}로, 가짜 연동을 처음 상태로 되돌린다.</li>
 *   <li>외부 연동은 가짜({@link FakeTrendingClient}, {@link FakeGitHubClient}, {@link FakeLlmClient},
 *       {@link RecordingMailSender}, {@link RecordingOperatorAlerts})만 쓴다. 테스트마다 외부 네트워크 요청이 0건인지 확인한다({@link NoExternalNetworkExtension}).</li>
 * </ul>
 *
 * 하위 클래스는 같은 컨텍스트를 나눠 쓰도록 {@code @SpringBootTest} 속성이나 {@code @MockitoBean}을 더하지 않는다.
 * 실행: {@code ./gradlew :app:test} (인수 테스트만: {@code --tests 'com.gitjoop.acceptance.*'}).
 */
@Tag("acceptance")
@ExtendWith(NoExternalNetworkExtension.class)
@SpringBootTest(properties = "gitjoop.schedule.enabled=false") // tick·미인증 정리를 등록하지 않는다. 단계는 직접 부른다 (BE-012)
@AutoConfigureMockMvc
@Import({PostgresContainerConfiguration.class, FakeExternalConfiguration.class})
public abstract class AcceptanceTest {

    @Autowired protected MutableClock clock;
    @Autowired protected FakeTrendingClient trending;
    @Autowired protected FakeGitHubClient github;
    @Autowired protected FakeLlmClient llm;
    @Autowired protected RecordingMailSender mailSender;
    @Autowired protected RecordingOperatorAlerts operatorAlerts;
    @Autowired protected TestData data;
    @Autowired protected JdbcTemplate jdbc;
    @Autowired protected MockMvc mvc;
    @Autowired private DatabaseCleaner databaseCleaner;

    /** 앱 전체를 띄울 때 넘기는 설정값. 형식은 {@code key=value}. */
    @DynamicPropertySource
    static void gitjoopProperties(DynamicPropertyRegistry registry) {
        register(registry, TestGitjoopProperties.REQUIRED);
        register(registry, TestGitjoopProperties.SECRETS);
    }

    private static void register(DynamicPropertyRegistry registry, String... properties) {
        for (String property : properties) {
            int eq = property.indexOf('=');
            String key = property.substring(0, eq);
            String value = property.substring(eq + 1);
            registry.add(key, () -> value);
        }
    }

    @BeforeEach
    void resetAcceptanceState() {
        databaseCleaner.clean();
        clock.reset();
        trending.reset();
        github.reset();
        llm.reset();
        mailSender.reset();
        operatorAlerts.reset();
    }
}
