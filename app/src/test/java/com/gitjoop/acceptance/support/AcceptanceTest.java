package com.gitjoop.acceptance.support;

import com.gitjoop.core.testsupport.DatabaseCleaner;
import com.gitjoop.core.testsupport.MutableClock;
import com.gitjoop.core.testsupport.PostgresContainerConfiguration;
import com.gitjoop.core.testsupport.TestGitjoopProperties;
import com.gitjoop.web.admin.access.AdminProperties;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

/**
 * 인수 테스트 기본 클래스 (TE-001). 상속하면:
 *
 * <ul>
 *   <li>앱 전체({@code GitjoopApplication})를 기본 프로필로 띄운다. DB는 Testcontainers {@code postgres:18}이고 Flyway가 적용된다.
 *       모든 인수 테스트가 같은 설정이라 앱과 컨테이너는 한 번만 뜬다(Spring 테스트 컨텍스트 캐시).</li>
 *   <li>필수 설정값 {@link TestGitjoopProperties#required()}와 테스트용 비밀값 {@link TestGitjoopProperties#secrets()}를 넘긴다
 *       (05-tickets.md §3.2).</li>
 *   <li>스케줄러를 끈다({@code gitjoop.schedule.enabled=false}). 하루 배치는 단계나 {@code DailyBatchRunner}를 직접 부른다.</li>
 *   <li>테스트마다 DB를 비우고, 시계를 {@link MutableClock#DEFAULT_START}로, 가짜 연동을 처음 상태로 되돌린다.</li>
 *   <li>외부 연동은 가짜({@link FakeTrendingClient}, {@link FakeGitHubClient}, {@link FakeLlmClient}, {@link FakeRepoInfoClient},
 *       {@link FakeRepoImageClient},
 *       {@link RecordingMailSender}, {@link RecordingOperatorAlerts})만 쓴다. 발송 대기는 {@link RecordingPauser}가 기록만 한다. 테스트마다 외부 네트워크 요청이 0건인지 확인한다({@link NoExternalNetworkExtension}).</li>
 * </ul>
 *
 * 관리 포트 요청(TE-020)은 이 클래스의 {@link #onAdminPort()}·{@link #getOnAdminPort}·{@link #postOnAdminPort}로만 만든다.
 * MockMvc에는 실제 커넥터가 없어 받은 포트를 관리 포트 설정값({@code gitjoop.admin.port})으로 두고, {@code Host: localhost:{관리 포트}},
 * POST에는 같은 {@code Origin}을 넣는다(gitjoop-docs#108). support 밖에서 포트를 직접 정하면 {@link AdminPortRequestGuardTest}가 실패한다.
 *
 * 하위 클래스는 같은 컨텍스트를 나눠 쓰도록 {@code @SpringBootTest} 속성이나 {@code @MockitoBean}을 더하지 않는다.
 * 실제 서버 포트로 요청해야 하는 테스트만 {@link RealServerTest}를 붙인다(TE-034).
 * 실행: {@code ./gradlew :app:test} (인수 테스트만: {@code --tests 'com.gitjoop.acceptance.*'}).
 */
@Tag("acceptance")
@ExtendWith(NoExternalNetworkExtension.class)
@SpringBootTest(properties = "gitjoop.schedule.enabled=false") // tick·미인증 정리를 등록하지 않는다. 단계는 직접 부른다 (BE-012)
@AutoConfigureMockMvc
@Import({PostgresContainerConfiguration.class, FakeExternalConfiguration.class})
public abstract class AcceptanceTest {

    @Autowired
    protected MutableClock clock;

    @Autowired
    protected FakeTrendingClient trending;

    @Autowired
    protected FakeGitHubClient github;

    @Autowired
    protected FakeLlmClient llm;

    @Autowired
    protected FakeRepoInfoClient repoInfo;

    @Autowired
    protected FakeRepoImageClient repoImages;

    @Autowired
    protected RecordingMailSender mailSender;

    @Autowired
    protected RecordingOperatorAlerts operatorAlerts;

    @Autowired
    protected RecordingPauser pauser;

    @Autowired
    protected TestData data;

    @Autowired
    protected JdbcTemplate jdbc;

    @Autowired
    protected MockMvc mvc;

    @Autowired
    private DatabaseCleaner databaseCleaner;

    @Autowired
    private AdminProperties adminProperties;

    /** 앱 전체를 띄울 때 넘기는 설정값: 필수 값과 가짜 비밀값 배열을 통째로 넘긴다 (TE-011). */
    @DynamicPropertySource
    static void gitjoopProperties(DynamicPropertyRegistry registry) {
        TestGitjoopProperties.asMap(TestGitjoopProperties.requiredAndSecrets())
                .forEach((key, value) -> registry.add(key, () -> value));
    }

    @BeforeEach
    void resetAcceptanceState() {
        databaseCleaner.clean();
        clock.reset();
        trending.reset();
        github.reset();
        llm.reset();
        repoInfo.reset();
        repoImages.reset();
        mailSender.reset();
        operatorAlerts.reset();
        pauser.reset();
    }

    // ── 관리 포트 요청 (TE-020) ─────────────────────────────────

    protected int adminPort() {
        return adminProperties.port();
    }

    /** 관리 포트 요청의 {@code Host} 값: {@code localhost:{관리 포트}}. */
    protected String adminHost() {
        return "localhost:" + adminPort();
    }

    /** 관리 포트 POST의 같은 {@code Origin} 값. */
    protected String sameOrigin() {
        return "http://" + adminHost();
    }

    /** 관리 포트로 들어온 요청 (MockMvc에는 실제 커넥터가 없어 받은 포트를 직접 정한다). */
    protected RequestPostProcessor onAdminPort() {
        return request -> {
            request.setLocalPort(adminPort());
            request.setServerPort(adminPort());
            request.setServerName("localhost");
            return request;
        };
    }

    /** 관리 포트·{@code Host: localhost}로 GET. */
    protected MvcResult getOnAdminPort(String path) throws Exception {
        return mvc.perform(MockMvcRequestBuilders.get(path).with(onAdminPort()).header(HttpHeaders.HOST, adminHost()))
                .andReturn();
    }

    /** 관리 포트·{@code Host: localhost}·같은 {@code Origin}으로 폼 POST. {@code params}는 이름, 값 순서. */
    protected MvcResult postOnAdminPort(String path, String... params) throws Exception {
        return postOnAdminPortWithOrigin(path, sameOrigin(), params);
    }

    /** 관리 포트·{@code Host: localhost}·주어진 {@code Origin}으로 폼 POST. {@code params}는 이름, 값 순서. */
    protected MvcResult postOnAdminPortWithOrigin(String path, String origin, String... params) throws Exception {
        MockHttpServletRequestBuilder request = MockMvcRequestBuilders.post(path)
                .with(onAdminPort())
                .header(HttpHeaders.HOST, adminHost())
                .header(HttpHeaders.ORIGIN, origin);
        for (int i = 0; i < params.length; i += 2) {
            request.param(params[i], params[i + 1]);
        }
        return mvc.perform(request).andReturn();
    }
}
