package com.gitjoop.batch.schedule;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import com.gitjoop.batch.admin.AdminBatchExecutor;
import com.gitjoop.batch.admin.AdminBatchService;
import com.gitjoop.batch.analyze.AnalyzeStep;
import com.gitjoop.batch.analyze.Reanalyzer;
import com.gitjoop.batch.collect.CollectStep;
import com.gitjoop.batch.detail.DetailStep;
import com.gitjoop.batch.schedule.FakeSteps.StepLog;
import com.gitjoop.batch.select.SelectStep;
import com.gitjoop.batch.send.PrepareStep;
import com.gitjoop.batch.send.SendStep;
import com.gitjoop.core.config.GitjoopProperties;
import com.gitjoop.core.delivery.DeliveryRepository;
import com.gitjoop.core.digest.DigestService;
import com.gitjoop.core.intro.IntroductionRepository;
import com.gitjoop.core.ops.DailyOpsStats;
import com.gitjoop.core.port.BatchStartResult;
import com.gitjoop.core.port.OperatorAlertPort;
import com.gitjoop.core.repo.RepoRepository;
import com.gitjoop.core.run.DailyRun;
import com.gitjoop.core.run.DailyRunRepository;
import com.gitjoop.core.run.DailyRunStatus;
import com.gitjoop.core.run.RunAlertRepository;
import com.gitjoop.core.testsupport.DatabaseCleaner;
import com.gitjoop.core.testsupport.MutableClock;
import com.gitjoop.core.testsupport.PostgresContainerConfiguration;
import com.gitjoop.core.testsupport.TestGitjoopProperties;
import com.gitjoop.core.trending.TrendingSnapshotRepository;
import com.gitjoop.mail.check.IntegrationCheckService;
import com.gitjoop.mail.send.DailyMailService;
import jakarta.persistence.EntityManager;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.support.StaticListableBeanFactory;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;

/**
 * BE-062 수용 기준: 05:00 tick이 오늘 행을 {@code COLLECTING}으로 새로 만들 때만 배치 시작 외부 연동 확인
 * ({@link IntegrationCheckService#checkOnBatchStart})을 별도 실행기에 맡긴다. 확인 서비스는 가짜(Mockito), 실행기는 동기
 * 실행기({@link BatchStartCheckExecutor#sync()})이고, "멈춘 확인"만 실제 스레드 실행기로 본다. 상태 전이는 실제 DB.
 * 컨텍스트는 {@link DailyBatchRunnerTest}와 같은 것을 쓰고(DB 연결 수를 늘리지 않음), 러너는 같은 빈과 가짜 확인 서비스로 만든다.
 */
@SpringBootTest(
        classes = RunnerTestApplication.class,
        properties = {
            TestGitjoopProperties.PUBLIC_BASE_URL,
            TestGitjoopProperties.OPERATOR_ADDRESS,
            TestGitjoopProperties.FROM_ADDRESS,
            "spring.jpa.hibernate.ddl-auto=validate"
        })
@Import(PostgresContainerConfiguration.class)
class BatchStartCheckTest {

    static final LocalDate TODAY = LocalDate.of(2026, 12, 1);

    final IntegrationCheckService check = mock(IntegrationCheckService.class);

    DailyBatchRunner runner;

    @Autowired
    DailyRunTransitions transitions;

    @Autowired
    DailyRunRepository runs;

    @Autowired
    StepLog steps;

    @Autowired
    MutableClock clock;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    ApplicationContext context;

    @BeforeEach
    void clean() {
        new DatabaseCleaner(jdbc).clean();
        steps.reset();
        runner = runnerWith(BatchStartCheckExecutor.sync());
    }

    private void at(String time) {
        clock.set(TODAY, LocalTime.parse(time));
    }

    private DailyRunStatus status() {
        return runs.findByRunDate(TODAY).orElseThrow().getStatus();
    }

    /** 앱을 다시 띄운 것처럼 같은 빈과 주어진 실행기·확인 서비스로 새 {@link DailyBatchRunner}를 만든다. */
    private DailyBatchRunner runnerWith(
            BatchStartCheckExecutor executor, ObjectProvider<IntegrationCheckService> integrationCheck) {
        return runnerWith(executor, integrationCheck, transitions);
    }

    private DailyBatchRunner runnerWith(
            BatchStartCheckExecutor executor,
            ObjectProvider<IntegrationCheckService> integrationCheck,
            DailyRunTransitions runTransitions) {
        return new DailyBatchRunner(
                new DailySteps(
                        context.getBean(CollectStep.class),
                        context.getBean(SelectStep.class),
                        context.getBean(DetailStep.class),
                        context.getBean(AnalyzeStep.class),
                        context.getBean(PrepareStep.class),
                        context.getBean(SendStep.class)),
                runTransitions,
                new DailyRunAlerts(
                        context.getBean(OperatorAlertPort.class), context.getBean(RunAlertRepository.class), clock),
                context.getBean(IntroductionRepository.class),
                new BatchTimeRules(clock, context.getBean(GitjoopProperties.class)),
                new BatchStartCheck(integrationCheck, executor),
                context.getBean(DailyOpsStats.class));
    }

    private DailyBatchRunner runnerWith(BatchStartCheckExecutor executor) {
        StaticListableBeanFactory beans = new StaticListableBeanFactory();
        beans.addBean("integrationCheckService", check);
        return runnerWith(executor, beans.getBeanProvider(IntegrationCheckService.class));
    }

    @Test
    void 오늘_행을_만든_tick만_그날_날짜로_1번_확인하고_다음_tick과_재시작_뒤에는_하지_않는다() {
        at("05:00");
        runner.tick();
        verify(check, times(1)).checkOnBatchStart(TODAY);
        assertThat(status()).isEqualTo(DailyRunStatus.READY);

        at("05:01");
        runner.tick();
        verify(check, times(1)).checkOnBatchStart(any());

        at("05:02");
        runnerWith(BatchStartCheckExecutor.sync()).tick();
        verify(check, times(1)).checkOnBatchStart(any());
    }

    @Test
    void 수집_놓침_행을_만드는_tick은_확인하지_않는다() {
        at("05:05");
        runner.tick();

        assertThat(status()).isEqualTo(DailyRunStatus.MISSED);
        verify(check, never()).checkOnBatchStart(any());
    }

    @Test
    void 관리_페이지_배치_실행과_관리용_명령은_확인하지_않는다() {
        at("05:00");
        AdminBatchService admin = new AdminBatchService(
                runner,
                transitions,
                AdminBatchExecutor.sync(),
                mock(Reanalyzer.class),
                context.getBean(RepoRepository.class),
                context.getBean(IntroductionRepository.class),
                context.getBean(DigestService.class),
                mock(DailyMailService.class),
                clock);
        try {
            assertThat(admin.startDailyBatch(TODAY)).isEqualTo(BatchStartResult.STARTED);
        } finally {
            admin.destroy();
        }
        assertThat(steps.steps()).contains("collect");

        LocalDate yesterday = TODAY.minusDays(1);
        new LocalBatchCommand(runner, clock).run(yesterday);
        assertThat(runs.findByRunDate(yesterday)).isPresent();

        verify(check, never()).checkOnBatchStart(any());
    }

    @Test
    void 확인이_실패해도_그날_수집_단계가_불린다() {
        doThrow(new IllegalStateException("확인 실패")).when(check).checkOnBatchStart(any());
        at("05:00");

        runner.tick();

        verify(check).checkOnBatchStart(TODAY);
        assertThat(steps.calls).startsWith("collect@COLLECTING");
        assertThat(status()).isEqualTo(DailyRunStatus.READY);
    }

    @Test
    void 확인이_끝나지_않아도_tick은_기다리지_않고_수집_단계가_불린다() throws Exception {
        CountDownLatch started = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        AtomicReference<String> checkThread = new AtomicReference<>();
        doAnswer(inv -> {
                    checkThread.set(Thread.currentThread().getName());
                    started.countDown();
                    release.await();
                    return null;
                })
                .when(check)
                .checkOnBatchStart(any());
        BatchStartCheckExecutor executor = BatchStartCheckExecutor.platformThread();
        ExecutorService tickThread = Executors.newSingleThreadExecutor(
                Thread.ofPlatform().name("test-tick").factory());
        try {
            at("05:00");
            DailyBatchRunner runner = runnerWith(executor);
            Future<?> tick = tickThread.submit(runner::tick);

            assertThatCode(() -> tick.get(10, TimeUnit.SECONDS))
                    .as("멈춘 확인을 기다리지 않고 tick이 끝남")
                    .doesNotThrowAnyException();
            assertThat(started.await(5, TimeUnit.SECONDS)).isTrue();
            assertThat(checkThread.get()).isEqualTo(BatchStartCheckExecutor.THREAD_NAME);
            assertThat(release.getCount()).as("확인은 아직 멈춰 있음").isEqualTo(1);
            assertThat(steps.calls).startsWith("collect@COLLECTING");
            assertThat(status()).isEqualTo(DailyRunStatus.READY);
        } finally {
            release.countDown();
            executor.close();
            tickThread.shutdownNow();
            assertThat(tickThread.awaitTermination(30, TimeUnit.SECONDS)).isTrue();
        }
        verify(check, timeout(5000)).checkOnBatchStart(TODAY);
    }

    @Test
    void find와_행_만들기_사이에_다른_쪽이_오늘_행을_만들면_확인하지_않는다() {
        at("05:00");
        transitions.createCollecting(TODAY, clock.instant());
        DailyRunTransitions racing =
                new DailyRunTransitions(
                        runs,
                        context.getBean(TrendingSnapshotRepository.class),
                        context.getBean(DeliveryRepository.class),
                        context.getBean(EntityManager.class),
                        context.getBean(PlatformTransactionManager.class)) {
                    private boolean first = true;

                    @Override
                    public Optional<DailyRun> find(LocalDate runDate) {
                        if (first) {
                            first = false;
                            return Optional.empty();
                        }
                        return super.find(runDate);
                    }
                };
        StaticListableBeanFactory beans = new StaticListableBeanFactory();
        beans.addBean("integrationCheckService", check);

        runnerWith(BatchStartCheckExecutor.sync(), beans.getBeanProvider(IntegrationCheckService.class), racing)
                .checkClock();

        verify(check, never()).checkOnBatchStart(any());
        assertThat(runs.findAll()).hasSize(1);
    }

    @Test
    void 확인_빈이_없으면_tick은_확인_없이_전과_같이_돈다() {
        at("05:00");
        runnerWith(
                        BatchStartCheckExecutor.sync(),
                        new StaticListableBeanFactory().getBeanProvider(IntegrationCheckService.class))
                .tick();

        assertThat(steps.calls)
                .isEqualTo(List.of(
                        "collect@COLLECTING",
                        "select@SELECTING",
                        "detail@FETCHING_DETAIL",
                        "analyze@ANALYZING",
                        "prepare@ANALYZING"));
        verify(check, never()).checkOnBatchStart(any());
    }
}
