package com.gitjoop.batch.schedule;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

import com.gitjoop.batch.admin.AdminBatchExecutor;
import com.gitjoop.batch.admin.AdminBatchService;
import com.gitjoop.batch.analyze.Reanalyzer;
import com.gitjoop.batch.collect.CollectStep.Result;
import com.gitjoop.batch.schedule.DailyBatchRunner.LockOwner;
import com.gitjoop.batch.schedule.FakeSteps.StepLog;
import com.gitjoop.core.digest.DigestService;
import com.gitjoop.core.intro.IntroductionRepository;
import com.gitjoop.core.port.AlertType;
import com.gitjoop.core.port.BatchStartResult;
import com.gitjoop.core.repo.RepoRepository;
import com.gitjoop.core.run.DailyRun;
import com.gitjoop.core.run.DailyRunRepository;
import com.gitjoop.core.run.DailyRunStatus;
import com.gitjoop.core.testsupport.DatabaseCleaner;
import com.gitjoop.core.testsupport.MutableClock;
import com.gitjoop.core.testsupport.PostgresContainerConfiguration;
import com.gitjoop.core.testsupport.TestGitjoopProperties;
import com.gitjoop.core.trending.TrendingPeriod;
import com.gitjoop.core.trending.TrendingSnapshot;
import com.gitjoop.core.trending.TrendingSnapshotRepository;
import com.gitjoop.mail.send.DailyMailService;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * BE-040 수용 기준: 날짜 잠금·관리 배치 실행·끝난 날 다시 열기·08:05 처리·실행기 닫기. 가짜 단계({@link FakeSteps})와 실제 DB로
 * 상태 전이를 보고, 관리 실행은 실제 실행기(플랫폼 스레드 1개)로 돌린다(동기 실행기라고 적은 테스트만 동기).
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
class AdminBatchLockTest {

    static final LocalDate TODAY = LocalDate.of(2026, 12, 1);
    static final Duration WAIT = Duration.ofSeconds(10);

    @Autowired
    DailyBatchRunner runner;

    @Autowired
    DailyRunTransitions transitions;

    @Autowired
    DailyRunRepository runs;

    @Autowired
    TrendingSnapshotRepository snapshots;

    @Autowired
    RepoRepository repos;

    @Autowired
    IntroductionRepository introductions;

    @Autowired
    DigestService digests;

    @Autowired
    StepLog steps;

    @Autowired
    MutableClock clock;

    @Autowired
    JdbcTemplate jdbc;

    final List<AdminBatchService> services = new ArrayList<>();

    @BeforeEach
    void clean() {
        new DatabaseCleaner(jdbc).clean();
        steps.reset();
    }

    @AfterEach
    void closeServices() {
        services.forEach(AdminBatchService::destroy);
        assertThat(runner.runningDates()).as("테스트가 잠금을 남기지 않음").isEmpty();
    }

    private AdminBatchService admin(AdminBatchExecutor executor) {
        AdminBatchService service = new AdminBatchService(
                runner,
                transitions,
                executor,
                mock(Reanalyzer.class),
                repos,
                introductions,
                digests,
                mock(DailyMailService.class),
                clock);
        services.add(service);
        return service;
    }

    private AdminBatchService admin() {
        return admin(AdminBatchExecutor.platformThread());
    }

    private void at(LocalDate date, String time) {
        clock.set(date, LocalTime.parse(time));
    }

    private DailyRunStatus status(LocalDate date) {
        return runs.findByRunDate(date).orElseThrow().getStatus();
    }

    private DailyRun row(LocalDate date, DailyRunStatus status) {
        DailyRun run = transitions.createCollecting(date, clock.instant());
        jdbc.update("update daily_run set status = ? where id = ?", status.name(), run.getId());
        return runs.findById(run.getId()).orElseThrow();
    }

    /** 관리 실행 스레드가 끝나 날짜를 놓을 때까지 기다린다. */
    private void awaitIdle() throws InterruptedException {
        long until = System.nanoTime() + WAIT.toNanos();
        while (!runner.runningDates().isEmpty()) {
            assertThat(System.nanoTime()).as("관리 실행이 끝나지 않음").isLessThan(until);
            Thread.sleep(10);
        }
    }

    /** {@code step}이 불리면 {@code entered}를 열고 {@code release}가 열릴 때까지 기다린다. */
    private void blockAt(String step, CountDownLatch entered, CountDownLatch release) {
        steps.onNext(step, () -> {
            entered.countDown();
            try {
                assertThat(release.await(WAIT.toSeconds(), TimeUnit.SECONDS)).isTrue();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new CancellationException("인터럽트");
            }
        });
    }

    // ── 날짜 잠금 ────────────────────────────────────────────────────

    @Test
    void 정기_배치가_오늘_단계를_도는_동안_관리_실행은_ALREADY_RUNNING이고_행_상태가_바뀌지_않는다() {
        AdminBatchService admin = admin();
        at(TODAY, "05:00");
        AtomicReference<BatchStartResult> result = new AtomicReference<>();
        AtomicReference<DailyRunStatus> statusAfter = new AtomicReference<>();
        AtomicReference<Set<LocalDate>> running = new AtomicReference<>();
        steps.onNext("detail", () -> {
            running.set(admin.runningDates());
            result.set(admin.startDailyBatch(TODAY));
            statusAfter.set(status(TODAY));
        });

        runner.tick();

        assertThat(running.get()).containsExactly(TODAY);
        assertThat(result.get()).isEqualTo(BatchStartResult.ALREADY_RUNNING);
        assertThat(statusAfter.get()).isEqualTo(DailyRunStatus.FETCHING_DETAIL);
        assertThat(steps.steps()).containsExactly("collect", "select", "detail", "analyze", "prepare"); // 겹쳐 돌지 않음
        assertThat(steps.analyzeDeadlines).as("정기 배치는 07:50 마감을 본다").containsExactly(true);
        assertThat(admin.runningDates()).isEmpty();
    }

    @Test
    void 관리_실행을_시작한_직후_같은_날짜는_ALREADY_RUNNING_다른_날짜는_OTHER_DATE_RUNNING이고_정기_배치는_단계를_부르지_않는다()
            throws InterruptedException {
        AdminBatchService admin = admin();
        at(TODAY, "15:00");
        CountDownLatch entered = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        blockAt("detail", entered, release);

        assertThat(admin.startDailyBatch(TODAY)).isEqualTo(BatchStartResult.STARTED);
        assertThat(entered.await(WAIT.toSeconds(), TimeUnit.SECONDS)).isTrue();

        assertThat(admin.runningDates()).containsExactly(TODAY);
        assertThat(admin.startDailyBatch(TODAY)).isEqualTo(BatchStartResult.ALREADY_RUNNING);
        assertThat(admin.startDailyBatch(TODAY.minusDays(1))).isEqualTo(BatchStartResult.OTHER_DATE_RUNNING);
        List<String> before = List.copyOf(steps.calls);
        runner.advanceToday(); // 15:00: 잡았다면 08:05가 지나 SEND_MISSED로 바꿨을 것
        runner.checkClock();
        assertThat(steps.calls).isEqualTo(before);
        assertThat(status(TODAY)).isEqualTo(DailyRunStatus.FETCHING_DETAIL);
        assertThat(runs.findByRunDate(TODAY.minusDays(1))).isEmpty();

        release.countDown();
        awaitIdle();

        assertThat(status(TODAY)).isEqualTo(DailyRunStatus.SENT);
        assertThat(steps.steps()).containsExactly("collect", "select", "detail", "analyze", "prepare", "send");
        assertThat(steps.analyzeDeadlines).as("관리 실행은 07:50 마감을 보지 않는다").containsExactly(false);
        assertThat(steps.alerts).isEmpty();
        assertThat(admin.startDailyBatch(TODAY.minusDays(1)))
                .as("끝나면 다른 날짜를 실행할 수 있다")
                .isEqualTo(BatchStartResult.STARTED);
        awaitIdle();
    }

    @Test
    void 단계가_예외로_끝나도_날짜를_놓는다() throws InterruptedException {
        AdminBatchService admin = admin();
        at(TODAY, "15:00");
        steps.onNext("select", () -> {
            throw new IllegalStateException("선별 실패");
        });

        assertThat(admin.startDailyBatch(TODAY)).isEqualTo(BatchStartResult.STARTED);
        awaitIdle();

        assertThat(status(TODAY)).isEqualTo(DailyRunStatus.SELECTING);
        assertThat(admin.runningDates()).isEmpty();
        assertThat(admin.startDailyBatch(TODAY)).isEqualTo(BatchStartResult.STARTED); // 다시 실행할 수 있음
        awaitIdle();
        assertThat(status(TODAY)).isEqualTo(DailyRunStatus.SENT);
    }

    @Test
    void 미래_날짜는_FUTURE_DATE_SENT_SENDING인_날은_ALREADY_SENT이고_단계를_부르지_않으며_행이_바뀌지_않는다() {
        AdminBatchService admin = admin(AdminBatchExecutor.sync());
        at(TODAY, "10:00");
        DailyRun sent = row(TODAY.minusDays(1), DailyRunStatus.SENT);
        DailyRun sending = row(TODAY.minusDays(2), DailyRunStatus.SENDING);

        assertThat(admin.startDailyBatch(TODAY.plusDays(1))).isEqualTo(BatchStartResult.FUTURE_DATE);
        assertThat(admin.startDailyBatch(sent.getRunDate())).isEqualTo(BatchStartResult.ALREADY_SENT);
        assertThat(admin.startDailyBatch(sending.getRunDate())).isEqualTo(BatchStartResult.ALREADY_SENT);

        assertThat(steps.calls).isEmpty();
        assertThat(runs.findByRunDate(TODAY.plusDays(1))).isEmpty();
        assertThat(runs.findById(sent.getId()).orElseThrow().getUpdatedAt()).isEqualTo(sent.getUpdatedAt());
        assertThat(status(sent.getRunDate())).isEqualTo(DailyRunStatus.SENT);
        assertThat(status(sending.getRunDate())).isEqualTo(DailyRunStatus.SENDING);
        assertThat(admin.runningDates()).isEmpty();
    }

    @Test
    void 오늘은_실행할_수_있다() {
        AdminBatchService admin = admin(AdminBatchExecutor.sync());
        at(TODAY, "00:10");

        assertThat(admin.startDailyBatch(TODAY)).isEqualTo(BatchStartResult.STARTED);

        assertThat(status(TODAY)).isEqualTo(DailyRunStatus.SENT);
    }

    @Test
    void 다른_실행이_날짜를_잡고_있으면_runDay는_단계를_부르지_않고_지금_상태를_돌려준다() {
        at(TODAY, "10:00");
        assertThat(runner.tryLock(TODAY, LockOwner.REANALYZE)).isTrue();
        try {
            assertThat(runner.runDay(TODAY)).isNull(); // 행도 없음
            row(TODAY, DailyRunStatus.SEND_MISSED);
            assertThat(runner.runDay(TODAY)).isEqualTo(DailyRunStatus.SEND_MISSED);
            assertThat(runner.tryLock(TODAY, LockOwner.ADMIN_BATCH)).isFalse();
            runner.unlock(TODAY, LockOwner.ADMIN_BATCH); // 잡은 쪽이 아니면 놓지 않음
            assertThat(runner.runningDates()).containsExactly(TODAY);
        } finally {
            runner.unlock(TODAY, LockOwner.REANALYZE);
        }
        assertThat(steps.calls).isEmpty();
        assertThat(runner.runDay(TODAY)).isEqualTo(DailyRunStatus.SEND_MISSED); // 끝 상태는 runDay가 다시 열지 않음
        assertThat(runner.runningDates()).isEmpty();
    }

    @Test
    void BE_053_다시_분석이_그날_날짜를_잡고_있으면_관리_실행은_ALREADY_RUNNING이고_끝난_날을_다시_열지_않는다() {
        AdminBatchService admin = admin(AdminBatchExecutor.sync());
        at(TODAY, "10:00");
        DailyRun missed = row(TODAY.minusDays(1), DailyRunStatus.SEND_MISSED);
        assertThat(runner.tryLock(missed.getRunDate(), LockOwner.REANALYZE)).isTrue();
        try {
            assertThat(admin.startDailyBatch(missed.getRunDate())).isEqualTo(BatchStartResult.ALREADY_RUNNING);
            assertThat(status(missed.getRunDate())).isEqualTo(DailyRunStatus.SEND_MISSED);
            assertThat(runner.runningDates()).containsExactly(missed.getRunDate());
        } finally {
            runner.unlock(missed.getRunDate(), LockOwner.REANALYZE);
        }
        assertThat(steps.calls).isEmpty();
        assertThat(admin.startDailyBatch(missed.getRunDate()))
                .as("다시 분석이 끝나면 실행할 수 있다")
                .isEqualTo(BatchStartResult.STARTED);
        assertThat(status(missed.getRunDate())).isEqualTo(DailyRunStatus.SENT);
    }

    // ── 08:05 ────────────────────────────────────────────────────────

    @Test
    void BE_053_다시_분석이_오늘_날짜를_잡고_있어도_08시05분_checkClock은_SEND_MISSED로_바꾼다() {
        at(TODAY, "05:00");
        row(TODAY, DailyRunStatus.ANALYZING);
        assertThat(runner.tryLock(TODAY, LockOwner.REANALYZE)).isTrue();
        try {
            at(TODAY, "08:05");
            runner.checkClock();
        } finally {
            runner.unlock(TODAY, LockOwner.REANALYZE);
        }

        assertThat(status(TODAY)).isEqualTo(DailyRunStatus.SEND_MISSED);
        assertThat(steps.alertTypes).containsExactly(AlertType.SEND_MISSED);
        assertThat(steps.calls).isEmpty();
    }

    @Test
    void 관리_배치_실행이_오늘_SEND_MISSED_날을_다시_도는_동안_08시10분_checkClock은_상태를_바꾸지_않고_알림도_없다() {
        AdminBatchService admin = admin(AdminBatchExecutor.sync()); // 동기 실행기
        at(TODAY, "05:00");
        row(TODAY, DailyRunStatus.SEND_MISSED);
        at(TODAY, "08:10");
        List<DailyRunStatus> seen = new ArrayList<>();
        steps.onNext("collect", () -> {
            runner.checkClock();
            seen.add(status(TODAY));
        });
        steps.onNext("analyze", () -> {
            runner.checkClock();
            seen.add(status(TODAY));
        });

        assertThat(admin.startDailyBatch(TODAY)).isEqualTo(BatchStartResult.STARTED);

        assertThat(seen).containsExactly(DailyRunStatus.COLLECTING, DailyRunStatus.ANALYZING);
        assertThat(steps.alerts).isEmpty();
        assertThat(status(TODAY)).isEqualTo(DailyRunStatus.SENT);
    }

    @Test
    void 정기_배치가_오늘을_잡고_AI_분석_중일_때_08시05분_checkClock은_지금처럼_SEND_MISSED로_바꾼다() {
        at(TODAY, "05:00");
        runner.checkClock();
        AtomicReference<DailyRunStatus> seen = new AtomicReference<>();
        steps.onNext("analyze", () -> {
            at(TODAY, "08:05");
            runner.checkClock();
            seen.set(status(TODAY));
        });

        runner.advanceToday();

        assertThat(seen.get()).isEqualTo(DailyRunStatus.SEND_MISSED);
        assertThat(status(TODAY)).isEqualTo(DailyRunStatus.SEND_MISSED);
        assertThat(steps.alertTypes).containsExactly(AlertType.SEND_MISSED);
    }

    @Test
    void BE_113_관리_실행이_보내는_중이면_tick이_여러_번_돌아도_SENDING을_끝내지_않는다() throws InterruptedException {
        AdminBatchService admin = admin();
        LocalDate past = TODAY.minusDays(3);
        at(TODAY, "15:00");
        row(TODAY, DailyRunStatus.SENT);
        CountDownLatch entered = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        blockAt("send", entered, release);
        assertThat(admin.startDailyBatch(past)).isEqualTo(BatchStartResult.STARTED);
        assertThat(entered.await(WAIT.toSeconds(), TimeUnit.SECONDS)).isTrue();

        for (int i = 0; i < 3; i++) {
            runner.tick();
            assertThat(status(past)).isEqualTo(DailyRunStatus.SENDING);
        }
        assertThat(admin.runningDates()).containsExactly(past);

        release.countDown();
        awaitIdle();
        assertThat(status(past)).isEqualTo(DailyRunStatus.SENT);
        assertThat(runs.findByRunDate(past).orElseThrow().isSendInterrupted()).isFalse();
        assertThat(steps.steps()).containsOnlyOnce("send");
        assertThat(steps.alerts).isEmpty();
    }

    // ── 앱 종료 ──────────────────────────────────────────────────────

    @Test
    void 실행기를_닫으면_관리_실행_스레드가_인터럽트되고_그날_상태는_진행_중이던_단계_그대로다() throws InterruptedException {
        AdminBatchService admin = admin();
        at(TODAY, "15:00");
        CountDownLatch entered = new CountDownLatch(1);
        AtomicBoolean interrupted = new AtomicBoolean();
        AtomicReference<String> thread = new AtomicReference<>();
        steps.onNext("detail", () -> {
            thread.set(Thread.currentThread().getName());
            entered.countDown();
            try {
                Thread.sleep(WAIT.multipliedBy(6));
            } catch (InterruptedException e) {
                interrupted.set(true);
                Thread.currentThread().interrupt();
                throw new CancellationException("앱 종료");
            }
        });
        assertThat(admin.startDailyBatch(TODAY)).isEqualTo(BatchStartResult.STARTED);
        assertThat(entered.await(WAIT.toSeconds(), TimeUnit.SECONDS)).isTrue();

        long begin = System.nanoTime();
        admin.destroy();

        assertThat(Duration.ofNanos(System.nanoTime() - begin)).isLessThan(WAIT);
        assertThat(thread.get()).isEqualTo(AdminBatchExecutor.THREAD_NAME);
        assertThat(interrupted).isTrue();
        assertThat(status(TODAY)).isEqualTo(DailyRunStatus.FETCHING_DETAIL);
        assertThat(admin.runningDates()).isEmpty();
        assertThat(steps.alerts).isEmpty();
    }

    @Test
    void 기본_종료_대기_시간은_30초이고_동기_실행기는_닫아도_아무_일도_없다() {
        assertThat(AdminBatchExecutor.TERMINATION_TIMEOUT).isEqualTo(Duration.ofSeconds(30));
        AdminBatchExecutor sync = AdminBatchExecutor.sync();
        sync.close();
        AdminBatchService admin = admin(sync);
        at(TODAY, "15:00");
        assertThat(admin.startDailyBatch(TODAY)).isEqualTo(BatchStartResult.STARTED);
        assertThat(status(TODAY)).isEqualTo(DailyRunStatus.SENT);
    }

    // ── 끝난 날 다시 열기 ────────────────────────────────────────────

    @Test
    void 수집_실패한_날을_다시_열면_실패_스냅샷을_지우고_preview를_비우고_COLLECTING이_된다() {
        at(TODAY, "05:00");
        Instant started = clock.instant();
        DailyRun run = row(TODAY, DailyRunStatus.COLLECT_FAILED);
        TrendingSnapshot failed = new TrendingSnapshot(run, TrendingPeriod.DAILY, false, 0, started);
        failed.setFailureReason("레포가 10개 미만: 0개");
        snapshots.save(failed);
        jdbc.update("update daily_run set preview = true where id = ?", run.getId());
        at(TODAY, "09:00");

        assertThat(transitions.reopenFinished(run.getId(), clock.instant())).isTrue();

        DailyRun reopened = runs.findById(run.getId()).orElseThrow();
        assertThat(reopened.getStatus()).isEqualTo(DailyRunStatus.COLLECTING);
        assertThat(reopened.getPreview()).isNull();
        assertThat(reopened.getCollectStartedAt()).as("이미 있으면 그대로").isEqualTo(started);
        assertThat(reopened.getUpdatedAt()).isEqualTo(clock.instant());
        assertThat(snapshots.findByRun(reopened)).isEmpty();
    }

    @Test
    void 수집_실패한_날을_다시_열어도_주간_스냅샷은_성공이든_실패든_그대로다() {
        for (boolean weeklySuccess : new boolean[] {true, false}) {
            LocalDate date = weeklySuccess ? TODAY : TODAY.minusDays(1);
            DailyRun run = row(date, DailyRunStatus.COLLECT_FAILED);
            snapshots.save(new TrendingSnapshot(run, TrendingPeriod.DAILY, false, 0, clock.instant()));
            snapshots.save(new TrendingSnapshot(run, TrendingPeriod.WEEKLY, weeklySuccess, 0, clock.instant()));

            assertThat(transitions.reopenFinished(run.getId(), clock.instant())).isTrue();

            assertThat(snapshots.findByRun(run)).isEmpty();
            assertThat(snapshots.findByRunAndPeriod(run, TrendingPeriod.WEEKLY))
                    .hasValueSatisfying(s -> assertThat(s.isSuccess()).isEqualTo(weeklySuccess));
        }
    }

    @Test
    void 수집_놓친_날을_다시_열면_collect_started_at을_지금으로_채우고_끝_상태가_아니면_열지_않는다() {
        at(TODAY, "05:10");
        transitions.createMissed(TODAY, clock.instant());
        DailyRun missed = runs.findByRunDate(TODAY).orElseThrow();
        assertThat(missed.getCollectStartedAt()).isNull();
        at(TODAY, "09:00");

        assertThat(transitions.reopenFinished(missed.getId(), clock.instant())).isTrue();
        assertThat(runs.findById(missed.getId()).orElseThrow().getCollectStartedAt())
                .isEqualTo(clock.instant());

        assertThat(transitions.reopenFinished(missed.getId(), clock.instant()))
                .as("COLLECTING은 열지 않음")
                .isFalse();
        DailyRun sent = row(TODAY.minusDays(1), DailyRunStatus.SENT);
        TrendingSnapshot ok = new TrendingSnapshot(sent, TrendingPeriod.DAILY, true, 25, clock.instant());
        snapshots.save(ok);
        assertThat(transitions.reopenFinished(sent.getId(), clock.instant())).isFalse();
        assertThat(status(sent.getRunDate())).isEqualTo(DailyRunStatus.SENT);
        assertThat(snapshots.findByRun(sent)).isPresent();
    }

    @Test
    void 수집_실패한_날을_관리_실행하면_다시_수집해_SENT까지_가고_다시_실패하면_COLLECT_FAILED_알림이_1통_더_간다() {
        AdminBatchService admin = admin(AdminBatchExecutor.sync());
        at(TODAY, "15:00");
        steps.collectResult = Result.FAILED;

        assertThat(admin.startDailyBatch(TODAY)).isEqualTo(BatchStartResult.STARTED);
        assertThat(status(TODAY)).isEqualTo(DailyRunStatus.COLLECT_FAILED);
        assertThat(admin.startDailyBatch(TODAY)).isEqualTo(BatchStartResult.STARTED);
        assertThat(status(TODAY)).isEqualTo(DailyRunStatus.COLLECT_FAILED);
        assertThat(steps.alertTypes).containsExactly(AlertType.COLLECT_FAILED, AlertType.COLLECT_FAILED);

        steps.collectResult = Result.SUCCESS;
        assertThat(admin.startDailyBatch(TODAY)).isEqualTo(BatchStartResult.STARTED);
        assertThat(status(TODAY)).isEqualTo(DailyRunStatus.SENT);
        assertThat(steps.steps())
                .containsExactly("collect", "collect", "collect", "select", "detail", "analyze", "prepare", "send");
    }
}
