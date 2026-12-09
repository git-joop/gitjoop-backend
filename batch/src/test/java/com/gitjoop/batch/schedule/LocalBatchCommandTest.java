package com.gitjoop.batch.schedule;

import static org.assertj.core.api.Assertions.assertThat;

import com.gitjoop.core.config.CoreConfiguration;
import com.gitjoop.core.run.DailyRun;
import com.gitjoop.core.run.DailyRunRepository;
import com.gitjoop.core.run.DailyRunStatus;
import com.gitjoop.core.testsupport.PostgresContainerConfiguration;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.DefaultApplicationArguments;
import org.springframework.boot.SpringBootConfiguration;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.context.TypeExcludeFilter;
import org.springframework.boot.env.YamlPropertySourceLoader;
import org.springframework.boot.persistence.autoconfigure.EntityScan;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.ApplicationContextInitializer;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.context.annotation.FilterType;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.core.env.PropertySource;
import org.springframework.core.io.FileSystemResource;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/**
 * BE-012 수용 기준: local 관리용 명령에 날짜를 지정하면 그 날짜의 {@code daily_run}으로 실행되고, 지난 날짜·07:50 이후에도 소개 행이
 * 가짜 응답의 전체 소개로 저장된다({@code DEADLINE_PASSED} 없음).
 *
 * <p>web을 뺀 실제 빈 전부(core·mail·batch)를 local 프로필로 띄우고, 설정은 {@code app}의 {@code application-local.yml}을
 * 그대로 읽는다(마감 끄기·스케줄러 끄기 두 줄 확인). 외부 연동은 BE-002·004·005·008의 local 가짜 빈이다.
 */
@SpringBootTest(classes = LocalBatchCommandTest.LocalBatchApplication.class)
@ContextConfiguration(initializers = LocalBatchCommandTest.AppLocalYaml.class)
@ActiveProfiles("local")
@Import({PostgresContainerConfiguration.class, LocalBatchCommandTest.LateClock.class})
class LocalBatchCommandTest {

    /** 지난 날짜(11/27)의 07:50도, 오늘(11/29)의 07:50도 지난 시각. */
    static final LocalDateTime NOW = LocalDateTime.of(2026, 11, 29, 15, 0);

    @TempDir
    static Path outbox;

    @DynamicPropertySource
    static void outbox(DynamicPropertyRegistry registry) {
        registry.add("gitjoop.mail-send.outbox-dir", () -> outbox.toString());
    }

    @Autowired
    LocalBatchCommand command;

    @Autowired
    org.springframework.context.ApplicationContext context;

    @Autowired
    DailyRunRepository runs;

    @Autowired
    JdbcTemplate jdbc;

    @Test
    void 지난_날짜로_실행해도_그_날짜의_daily_run으로_전체_소개가_저장되고_발송까지_간다() throws IOException {
        LocalDate past = LocalDate.of(2026, 11, 27);

        command.run(new DefaultApplicationArguments("--" + LocalBatchCommand.OPTION + "=" + past));

        DailyRun run = runs.findByRunDate(past).orElseThrow();
        assertThat(run.getStatus()).isEqualTo(DailyRunStatus.SENT);
        assertThat(run.isSendInterrupted()).isFalse();
        assertThat(runs.findByRunDate(NOW.toLocalDate())).isEmpty();

        List<Map<String, Object>> intros = jdbc.queryForList(
                "select final_volume, analysis_status, hook from introduction where run_id = ? order by rank",
                run.getId());
        assertThat(intros).hasSize(10);
        assertThat(intros).allSatisfy(intro -> {
            assertThat(intro.get("final_volume")).isEqualTo("FULL");
            assertThat(intro.get("analysis_status")).isEqualTo("DONE");
            assertThat(intro.get("hook")).isNotNull();
        });
        assertThat(jdbc.queryForObject(
                        "select count(*) from introduction where analysis_status = 'DEADLINE_PASSED'", Integer.class))
                .isZero();
        try (var files = Files.list(outbox)) {
            assertThat(files.map(Path::toString)).anyMatch(name -> name.endsWith(".meta.txt")); // 미리보기 1통
        }
    }

    @Test
    void local_프로필에서는_Scheduled_작업이_등록되지_않는다() {
        assertThat(context.getBeansOfType(DailyBatchScheduler.class)).isEmpty();
        assertThat(context.getBeansOfType(PendingSubscriptionCleanup.class)).isEmpty();
        assertThat(context.getBeansOfType(org.springframework.scheduling.config.ScheduledTaskHolder.class)
                        .values())
                .flatMap(org.springframework.scheduling.config.ScheduledTaskHolder::getScheduledTasks)
                .isEmpty();
    }

    @Test
    void 날짜를_빼면_오늘_쉼표로_주면_차례로_돈다() {
        assertThat(command.dates(List.of())).containsExactly(NOW.toLocalDate());
        assertThat(command.dates(List.of("2026-11-27,2026-11-28")))
                .containsExactly(LocalDate.of(2026, 11, 27), LocalDate.of(2026, 11, 28));
    }

    /** web을 뺀 앱 조립. 다른 테스트용 시작점(@SpringBootApplication)과 테스트 설정은 훑지 않는다. */
    @SpringBootConfiguration
    @EnableAutoConfiguration
    @EntityScan("com.gitjoop.core")
    @EnableJpaRepositories("com.gitjoop.core")
    @ComponentScan(
            basePackages = "com.gitjoop",
            excludeFilters = {
                @ComponentScan.Filter(type = FilterType.ANNOTATION, classes = SpringBootConfiguration.class),
                @ComponentScan.Filter(type = FilterType.ASSIGNABLE_TYPE, classes = FakeSteps.class),
                @ComponentScan.Filter(type = FilterType.CUSTOM, classes = TypeExcludeFilter.class)
            })
    static class LocalBatchApplication {}

    @TestConfiguration(proxyBeanMethods = false)
    static class LateClock {
        @Bean
        @Primary
        Clock lateClock() {
            return Clock.fixed(NOW.atZone(CoreConfiguration.ZONE).toInstant(), CoreConfiguration.ZONE);
        }
    }

    /** app 모듈의 application-local.yml을 그대로 설정에 넣는다(batch 테스트 클래스패스에는 없음). */
    static class AppLocalYaml implements ApplicationContextInitializer<ConfigurableApplicationContext> {
        @Override
        public void initialize(ConfigurableApplicationContext context) {
            try {
                for (PropertySource<?> source : new YamlPropertySourceLoader()
                        .load("app-local", new FileSystemResource("../app/src/main/resources/application-local.yml"))) {
                    context.getEnvironment().getPropertySources().addLast(source);
                }
            } catch (IOException e) {
                throw new IllegalStateException(e);
            }
        }
    }
}
