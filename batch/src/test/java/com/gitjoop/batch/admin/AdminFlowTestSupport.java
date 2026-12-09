package com.gitjoop.batch.admin;

import com.gitjoop.batch.analyze.AnalyzeStep;
import com.gitjoop.batch.analyze.LlmClient;
import com.gitjoop.batch.collect.CollectStep;
import com.gitjoop.batch.collect.TrendingClient;
import com.gitjoop.batch.detail.DetailStep;
import com.gitjoop.batch.detail.GitHubClient;
import com.gitjoop.batch.schedule.DailyBatchRunner;
import com.gitjoop.batch.schedule.DailyRunTransitions;
import com.gitjoop.batch.select.SelectStep;
import com.gitjoop.core.port.OperatorAlertPort;
import com.gitjoop.core.run.DailyRun;
import com.gitjoop.core.run.DailyRunRepository;
import com.gitjoop.core.run.DailyRunStatus;
import com.gitjoop.core.testsupport.DatabaseCleaner;
import com.gitjoop.core.testsupport.MutableClock;
import com.gitjoop.core.testsupport.PostgresContainerConfiguration;
import com.gitjoop.core.testsupport.TestGitjoopProperties;
import com.gitjoop.mail.send.MailSender;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.config.BeanFactoryPostProcessor;
import org.springframework.beans.factory.config.ConfigurableListableBeanFactory;
import org.springframework.beans.factory.support.BeanDefinitionRegistry;
import org.springframework.boot.SpringBootConfiguration;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.context.TypeExcludeFilter;
import org.springframework.boot.persistence.autoconfigure.EntityScan;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.context.annotation.FilterType;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * 관리 실행 흐름 테스트의 공통 조립. web을 뺀 실제 빈 전부(core·mail·batch)를 띄우고, 외부 연동 5개
 * (Trending·GitHub·LLM·메일 발송·운영자 알림)만 {@link AdminFakes}로 바꾼다(실제 구현 빈은 정의 단계에서 지움).
 * 관리 실행 실행기는 동기 실행기({@link AdminBatchExecutor#sync()}), 스케줄러는 끈다. 시계는 {@link MutableClock}.
 */
@SpringBootTest(
        classes = AdminFlowTestSupport.App.class,
        properties = {
            TestGitjoopProperties.PUBLIC_BASE_URL,
            TestGitjoopProperties.OPERATOR_ADDRESS,
            TestGitjoopProperties.FROM_ADDRESS,
            TestGitjoopProperties.RESEND_API_KEY,
            TestGitjoopProperties.GITHUB_TOKEN,
            TestGitjoopProperties.ANTHROPIC_API_KEY,
            TestGitjoopProperties.RESEND_WEBHOOK_SECRET,
            TestGitjoopProperties.DISCORD_WEBHOOK_URL,
            "gitjoop.schedule.enabled=false"
        })
@Import({PostgresContainerConfiguration.class, AdminFlowTestSupport.Fakes.class})
abstract class AdminFlowTestSupport {

    /** 지난 날짜. 시계는 그다음 날 15:00(그날 07:50·08:05가 지남). */
    static final LocalDate PAST = LocalDate.of(2026, 11, 20);

    static final String OPERATOR = TestGitjoopProperties.OPERATOR_ADDRESS_VALUE;
    static final List<String> SUBSCRIBERS = List.of("a@gitjoop.test", "b@gitjoop.test");

    @Autowired
    AdminBatchService admin;

    @Autowired
    DailyBatchRunner runner;

    @Autowired
    DailyRunTransitions transitions;

    @Autowired
    DailyRunRepository runs;

    @Autowired
    CollectStep collectStep;

    @Autowired
    SelectStep selectStep;

    @Autowired
    DetailStep detailStep;

    @Autowired
    AnalyzeStep analyzeStep;

    @Autowired
    AdminFakes.Trending trending;

    @Autowired
    AdminFakes.GitHub github;

    @Autowired
    AdminFakes.Llm llm;

    @Autowired
    AdminFakes.Mail mail;

    @Autowired
    AdminFakes.Alerts alerts;

    @Autowired
    MutableClock clock;

    @Autowired
    JdbcTemplate jdbc;

    @BeforeEach
    void resetAll() {
        new DatabaseCleaner(jdbc).clean();
        trending.reset();
        github.reset();
        llm.reset();
        mail.reset();
        alerts.reset();
        clock.set(PAST.plusDays(1), LocalTime.of(15, 0));
        int n = 0;
        for (String email : SUBSCRIBERS) {
            n++;
            jdbc.update("""
                    insert into subscriber (email, status, consented_at, unsubscribe_token, activated_at, created_at)
                    values (?, 'ACTIVE', now(), ?, now(), now())""", email, "token-" + n);
        }
    }

    DailyRun run(LocalDate date) {
        return runs.findByRunDate(date).orElseThrow();
    }

    DailyRunStatus status(LocalDate date) {
        return run(date).getStatus();
    }

    int count(String sql, Object... args) {
        Integer n = jdbc.queryForObject(sql, Integer.class, args);
        return n == null ? 0 : n;
    }

    /** 그날 소개 행의 hook(순위 → hook). */
    Map<Integer, String> hooks(long runId) {
        Map<Integer, String> hooks = new HashMap<>();
        jdbc.query(
                "select rank, hook from introduction where run_id = ?",
                rs -> {
                    hooks.put(rs.getInt("rank"), rs.getString("hook"));
                },
                runId);
        return hooks;
    }

    /**
     * AI 분석 도중 08:05가 지나 {@code SEND_MISSED}가 된 날을 만든다: 수집·선별·상세 수집을 실제 단계로 하고, AI 분석 뒤
     * 6~10위를 대기({@code PENDING})로 되돌린다(1~5위는 전체 소개). {@code preview}는 {@code previewFixed}로 고정한다.
     * 가짜 외부 연동의 기록은 비운다.
     */
    DailyRun sendMissedWhileAnalyzing(boolean previewFixed) {
        DailyRun run = transitions.createCollecting(PAST, clock.instant());
        long id = run.getId();
        collectStep.run(id);
        transitions.transition(id, DailyRunStatus.COLLECTING, DailyRunStatus.SELECTING, clock.instant());
        selectStep.run(id);
        transitions.transition(id, DailyRunStatus.SELECTING, DailyRunStatus.FETCHING_DETAIL, clock.instant());
        detailStep.run(id);
        transitions.transition(id, DailyRunStatus.FETCHING_DETAIL, DailyRunStatus.ANALYZING, clock.instant());
        analyzeStep.run(id, false);
        jdbc.update("""
                update introduction set analysis_status = 'PENDING', hook = null, one_liner = null, easy_explanation = null,
                       reason = null, evidence_ids = null, detail = null, input_tokens = null, output_tokens = null,
                       cost_usd = null, ai_raw_output = null, analyzed_at = null
                where run_id = ? and rank > 5""", id);
        jdbc.update("update daily_run set status = 'SEND_MISSED', preview = ? where id = ?", previewFixed, id);
        trending.reset();
        github.reset();
        llm.reset();
        mail.reset();
        alerts.reset();
        return runs.findById(id).orElseThrow();
    }

    /** web을 뺀 앱 조립. 다른 테스트용 시작점(@SpringBootConfiguration)·가짜 단계·테스트 설정은 훑지 않는다. */
    @SpringBootConfiguration
    @EnableAutoConfiguration
    @EntityScan("com.gitjoop.core")
    @EnableJpaRepositories("com.gitjoop.core")
    @ComponentScan(
            basePackages = "com.gitjoop",
            excludeFilters = {
                @ComponentScan.Filter(type = FilterType.ANNOTATION, classes = SpringBootConfiguration.class),
                @ComponentScan.Filter(
                        type = FilterType.REGEX,
                        pattern = "com\\.gitjoop\\.batch\\.schedule\\.FakeSteps.*"),
                @ComponentScan.Filter(type = FilterType.CUSTOM, classes = TypeExcludeFilter.class)
            })
    static class App {}

    @TestConfiguration(proxyBeanMethods = false)
    static class Fakes {

        static final Set<String> FAKE_NAMES = Set.of("fakeTrending", "fakeGitHub", "fakeLlm", "fakeMail", "fakeAlerts");
        static final List<Class<?>> REPLACED = List.of(
                TrendingClient.class, GitHubClient.class, LlmClient.class, MailSender.class, OperatorAlertPort.class);

        @Bean
        @Primary
        MutableClock flowClock() {
            return new MutableClock();
        }

        @Bean
        @Primary
        AdminBatchExecutor syncAdminBatchExecutor() {
            return AdminBatchExecutor.sync();
        }

        @Bean
        AdminFakes.NoPause noPause() {
            return new AdminFakes.NoPause();
        }

        @Bean
        AdminFakes.Trending fakeTrending() {
            return new AdminFakes.Trending();
        }

        @Bean
        AdminFakes.GitHub fakeGitHub() {
            return new AdminFakes.GitHub();
        }

        @Bean
        AdminFakes.Llm fakeLlm() {
            return new AdminFakes.Llm();
        }

        @Bean
        AdminFakes.Mail fakeMail() {
            return new AdminFakes.Mail();
        }

        @Bean
        AdminFakes.Alerts fakeAlerts() {
            return new AdminFakes.Alerts();
        }

        /** 가짜가 아닌 외부 연동 구현 빈 정의를 지운다. */
        @Bean
        static BeanFactoryPostProcessor removeRealExternalClients() {
            return beanFactory -> removeRealBeans(beanFactory);
        }

        private static void removeRealBeans(ConfigurableListableBeanFactory beanFactory) {
            BeanDefinitionRegistry registry = (BeanDefinitionRegistry) beanFactory;
            for (Class<?> type : REPLACED) {
                for (String name : beanFactory.getBeanNamesForType(type, true, false)) {
                    if (!FAKE_NAMES.contains(name) && registry.containsBeanDefinition(name)) {
                        registry.removeBeanDefinition(name);
                    }
                }
            }
        }
    }
}
