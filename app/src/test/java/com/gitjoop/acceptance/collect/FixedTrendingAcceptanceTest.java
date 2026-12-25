package com.gitjoop.acceptance.collect;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

import com.gitjoop.GitjoopApplication;
import com.gitjoop.acceptance.support.FakeGitHubClient;
import com.gitjoop.acceptance.support.FakeLlmClient;
import com.gitjoop.acceptance.support.FakeRepoImageClient;
import com.gitjoop.acceptance.support.FakeRepoInfoClient;
import com.gitjoop.acceptance.support.NoExternalNetworkExtension;
import com.gitjoop.acceptance.support.RealServerClient;
import com.gitjoop.batch.admin.AdminBatchExecutor;
import com.gitjoop.batch.collect.FixedTrendingClient;
import com.gitjoop.batch.collect.JsoupTrendingClient;
import com.gitjoop.batch.collect.LocalFakeTrendingClient;
import com.gitjoop.batch.collect.TrendingClient;
import com.gitjoop.core.testsupport.MutableClock;
import com.gitjoop.core.testsupport.PostgresContainerConfiguration;
import com.gitjoop.core.testsupport.TestGitjoopProperties;
import com.gitjoop.web.admin.access.AdminConnector;
import java.net.http.HttpRequest.BodyPublishers;
import java.net.http.HttpResponse;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.ApplicationContext;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.core.env.SystemEnvironmentPropertySource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.postgresql.PostgreSQLContainer;

/**
 * BE-124: 앱 전체를 띄워 정해 둔 Trending 목록을 확인한다. {@code AcceptanceTest}는 {@link TrendingClient}의 실제 빈을 모두 지우므로
 * 쓰지 않고, 이 앱은 {@code TrendingClient}만 앱이 고른 그대로 두고 GitHub·Claude를 가짜로 바꾼다.
 * 값은 개발 스택처럼 환경 변수 이름으로도 넘겨 본다.
 */
@Tag("acceptance")
@ExtendWith(NoExternalNetworkExtension.class)
@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {"gitjoop.schedule.enabled=false", "gitjoop.admin.port=0"})
@ActiveProfiles("dev")
@Import(PostgresContainerConfiguration.class)
class FixedTrendingAcceptanceTest {

    private static final String ENV_NAME = "GITJOOP_TRENDING_FIXEDREPOS";
    private static final List<String> REPOS = List.of(
            "zeta/one",
            "alpha/two",
            "mid/three",
            "beta/four",
            "yak/five",
            "cat/six",
            "dog/seven",
            "xen/eight",
            "elk/nine",
            "fox/ten");

    @TempDir
    static Path outbox;

    @DynamicPropertySource
    static void gitjoopProperties(DynamicPropertyRegistry registry) {
        devProperties().forEach((key, value) -> registry.add(key, () -> value));
        registry.add("gitjoop.trending.fixed-repos", () -> String.join(",", REPOS));
        registry.add("gitjoop.mail-send.outbox-dir", outbox::toString);
    }

    private static Map<String, String> devProperties() {
        Map<String, String> properties = TestGitjoopProperties.asMap(TestGitjoopProperties.requiredAndSecrets());
        properties.put("gitjoop.secrets.resend-api-key", "");
        return properties;
    }

    @TestConfiguration(proxyBeanMethods = false)
    static class FakesExceptTrending {

        @Bean
        @Primary
        MutableClock testClock() {
            return new MutableClock();
        }

        @Bean
        @Primary
        FakeGitHubClient fakeGitHubClient() {
            return new FakeGitHubClient();
        }

        @Bean
        @Primary
        FakeLlmClient fakeLlmClient(MutableClock testClock) {
            return new FakeLlmClient(testClock);
        }

        @Bean
        @Primary
        FakeRepoInfoClient fakeRepoInfoClient() {
            return new FakeRepoInfoClient();
        }

        @Bean
        @Primary
        FakeRepoImageClient fakeRepoImageClient() {
            return new FakeRepoImageClient();
        }

        @Bean
        @Primary
        AdminBatchExecutor syncAdminBatchExecutor() {
            return AdminBatchExecutor.sync();
        }
    }

    @Autowired
    ApplicationContext context;

    @Autowired
    AdminConnector admin;

    @Autowired
    FakeGitHubClient github;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    PostgreSQLContainer postgres;

    @Test
    void dev에서_관리_페이지로_하루를_실행하면_적은_순서대로_1위부터_10위다() throws Exception {
        assertThat(context.getBeansOfType(TrendingClient.class).values())
                .singleElement()
                .isInstanceOf(FixedTrendingClient.class);
        REPOS.forEach(github::givenRepo);
        String today = MutableClock.DEFAULT_START.toLocalDate().toString();
        int port = admin.localPort().orElseThrow();

        HttpResponse<String> response = new RealServerClient(port)
                .post(
                        "/admin/batch",
                        Map.of(
                                "Content-Type",
                                "application/x-www-form-urlencoded",
                                "Origin",
                                "http://localhost:" + port),
                        BodyPublishers.ofString("date=" + today));

        assertThat(response.statusCode()).isEqualTo(303);
        assertThat(response.headers().firstValue("Location"))
                .hasValueSatisfying(location -> assertThat(location).endsWith("notice=BATCH_STARTED"));
        List<String> expected = IntStream.range(0, REPOS.size())
                .mapToObj(i -> (i + 1) + " " + REPOS.get(i) + " 1000 100")
                .toList();
        assertThat(entries(today, "DAILY")).isEqualTo(expected);
        assertThat(entries(today, "WEEKLY")).isEqualTo(expected);
        assertThat(jdbc.queryForObject(
                        "select count(*) from introduction i join daily_run r on r.id = i.run_id where r.run_date = ?::date",
                        Integer.class,
                        today))
                .isEqualTo(10);
    }

    @ParameterizedTest
    @CsvSource({"'', false", "local, true"})
    void 운영과_local은_환경_변수에_값이_있어도_쓰지_않는다(String profile, boolean local) {
        try (ConfigurableApplicationContext app = start(profile, String.join(",", REPOS))) {
            assertThat(app.getEnvironment().getProperty("gitjoop.trending.fixed-repos"))
                    .as("값은 앱까지 넘어왔다")
                    .isEqualTo(String.join(",", REPOS));
            assertThat(app.getBeansOfType(TrendingClient.class).values())
                    .singleElement()
                    .isInstanceOf(local ? LocalFakeTrendingClient.class : JsoupTrendingClient.class);
        }
    }

    @Test
    void dev는_환경_변수의_값을_쓴다() {
        try (ConfigurableApplicationContext app = start("dev", String.join(",", REPOS))) {
            assertThat(app.getBeansOfType(TrendingClient.class).values())
                    .singleElement()
                    .isInstanceOf(FixedTrendingClient.class);
        }
    }

    @Test
    void dev에서_값이_비어_있으면_실제_Trending을_읽는다() {
        try (ConfigurableApplicationContext app = start("dev", "")) {
            assertThat(app.getBeansOfType(TrendingClient.class).values())
                    .singleElement()
                    .isInstanceOf(JsoupTrendingClient.class);
        }
    }

    @Test
    void dev에서_9개거나_겹치거나_주소_모양이면_앱이_뜨지_않고_이유를_말한다() {
        String nine = String.join(",", REPOS.subList(0, 9));

        assertDoesNotStart(nine, "레포가 10개 미만: 9개");
        assertDoesNotStart(nine + ",zeta/one", "zeta/one이(가) 두 번 나옴");
        assertDoesNotStart(
                nine + ",https://github.com/fox/ten", "10번째 'https://github.com/fox/ten'이(가) owner/name 모양이 아님");
    }

    private void assertDoesNotStart(String repos, String reason) {
        assertThat(catchThrowable(() -> start("dev", repos).close()))
                .rootCause()
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining(ENV_NAME)
                .hasMessageContaining(reason);
    }

    private List<String> entries(String date, String period) {
        return jdbc.queryForList("""
                select concat_ws(' ', e.rank, p.full_name, e.total_stars, e.today_stars, e.description, e.language)
                from trending_entry e
                join trending_snapshot s on s.id = e.snapshot_id
                join daily_run r on r.id = s.run_id
                join repository p on p.id = e.repo_id
                where r.run_date = ?::date and s.period = ? and s.success
                order by e.rank
                """, String.class, date, period);
    }

    /** 같은 DB로 앱을 하나 더 띄운다(웹 서버 없이). Trending 값은 환경 변수로만 넘긴다. */
    private ConfigurableApplicationContext start(String profile, String repos) {
        Map<String, String> properties = profile.equals("dev")
                ? devProperties()
                : TestGitjoopProperties.asMap(TestGitjoopProperties.requiredAndSecrets());
        List<String> args = new ArrayList<>(List.of(
                "--spring.profiles.active=" + profile,
                "--spring.docker.compose.enabled=false",
                "--gitjoop.schedule.enabled=false",
                "--gitjoop.mail-send.outbox-dir=" + outbox,
                "--spring.datasource.url=" + postgres.getJdbcUrl(),
                "--spring.datasource.username=" + postgres.getUsername(),
                "--spring.datasource.password=" + postgres.getPassword()));
        args.addAll(List.of(TestGitjoopProperties.asArgs(properties)));
        return new SpringApplicationBuilder(GitjoopApplication.class)
                .web(WebApplicationType.NONE)
                .initializers(app -> app.getEnvironment()
                        .getPropertySources()
                        .addFirst(
                                new SystemEnvironmentPropertySource("test-systemEnvironment", Map.of(ENV_NAME, repos))))
                .run(args.toArray(String[]::new));
    }
}
