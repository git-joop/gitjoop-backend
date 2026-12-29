package com.gitjoop.batch.schedule;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.gitjoop.batch.collect.CollectStep;
import com.gitjoop.batch.schedule.DailyBatchRunner.LockOwner;
import com.gitjoop.batch.schedule.DailyRunTransitions.SendFinish;
import com.gitjoop.batch.schedule.FakeSteps.StepLog;
import com.gitjoop.core.delivery.DeliveryStatus;
import com.gitjoop.core.delivery.SendQuota;
import com.gitjoop.core.intro.AnalysisStatus;
import com.gitjoop.core.intro.EntryKind;
import com.gitjoop.core.intro.IntroVolume;
import com.gitjoop.core.intro.Introduction;
import com.gitjoop.core.intro.IntroductionRepository;
import com.gitjoop.core.intro.ShortReason;
import com.gitjoop.core.ops.DailyOpsStats;
import com.gitjoop.core.port.AlertType;
import com.gitjoop.core.port.OperatorAlertPort;
import com.gitjoop.core.repo.Repo;
import com.gitjoop.core.repo.RepoRepository;
import com.gitjoop.core.run.DailyRun;
import com.gitjoop.core.run.DailyRunRepository;
import com.gitjoop.core.run.DailyRunStatus;
import com.gitjoop.core.run.RunAlertRepository;
import com.gitjoop.core.subscription.Subscriber;
import com.gitjoop.core.subscription.SubscriberRepository;
import com.gitjoop.core.testsupport.DatabaseCleaner;
import com.gitjoop.core.testsupport.DeliveryBuilder;
import com.gitjoop.core.testsupport.MutableClock;
import com.gitjoop.core.testsupport.PostgresContainerConfiguration;
import com.gitjoop.core.testsupport.TestGitjoopProperties;
import jakarta.persistence.EntityManager;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.CancellationException;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * BE-012 수용 기준: 고정 시계와 가짜 단계(상태를 바꾸지 않음)로 상태 전이·시각 규칙·운영자 알림을 실제 DB(postgres:18)에서 확인한다.
 * 가짜 단계는 불릴 때 {@code "단계@그때 상태"}를 남기므로, 기록이 곧 "단계가 끝날 때마다 상태가 다음 단계로 바뀐다"의 증거다.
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
class DailyBatchRunnerTest {

    static final LocalDate TODAY = LocalDate.of(2026, 12, 1);

    @Autowired
    DailyBatchRunner runner;

    @Autowired
    DailyRunTransitions transitions;

    @Autowired
    DailyRunRepository runs;

    @Autowired
    StepLog steps;

    @Autowired
    IntroductionRepository introductions;

    @Autowired
    RepoRepository repos;

    @Autowired
    MutableClock clock;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    SubscriberRepository subscribers;

    @Autowired
    TransactionTemplate tx;

    @Autowired
    EntityManager em;

    @Autowired
    ApplicationContext context;

    ListAppender<ILoggingEvent> logs;
    Logger runnerLogger;

    @BeforeEach
    void clean() {
        new DatabaseCleaner(jdbc).clean();
        steps.reset();
        runnerLogger = (Logger) LoggerFactory.getLogger(DailyBatchRunner.class);
        logs = new ListAppender<>();
        logs.start();
        runnerLogger.addAppender(logs);
    }

    @AfterEach
    void restore() {
        restoreFinish();
        runnerLogger.detachAppender(logs);
    }

    /** 앱을 다시 시작한 것처럼 같은 빈으로 새 {@link DailyBatchRunner}를 만든다(메모리의 실패 횟수가 없어짐). */
    private DailyBatchRunner restartedRunner() {
        return context.getAutowireCapableBeanFactory().createBean(DailyBatchRunner.class);
    }

    private List<String> runAlertKeys() {
        return jdbc.queryForList("select alert_key from run_alert order by alerted_at, alert_key", String.class);
    }

    private List<ILoggingEvent> stepFailureLogs() {
        return logs.list.stream()
                .filter(e -> e.getFormattedMessage().contains("단계 실패"))
                .toList();
    }

    private void at(String time) {
        clock.set(TODAY, LocalTime.parse(time));
    }

    private DailyRun today() {
        return runs.findByRunDate(TODAY).orElseThrow();
    }

    private DailyRunStatus status() {
        return today().getStatus();
    }

    // ── 정상 흐름 ────────────────────────────────────────────────────

    @Test
    void 단계가_끝날_때마다_상태가_다음_단계로_바뀌고_발송까지_간다() {
        at("05:03");
        runner.tick();

        // 05:03에 수집을 시작하고, 08:00 전이라 READY에서 멈춘다
        assertThat(steps.calls)
                .containsExactly(
                        "collect@COLLECTING",
                        "select@SELECTING",
                        "detail@FETCHING_DETAIL",
                        "analyze@ANALYZING",
                        "prepare@ANALYZING"); // READY는 AnalyzeStep → PrepareStep 다음
        DailyRun ready = today();
        assertThat(ready.getStatus()).isEqualTo(DailyRunStatus.READY);
        assertThat(ready.getCollectStartedAt()).isEqualTo(clock.instant());
        assertThat(ready.getReadyAt()).isEqualTo(clock.instant());
        assertThat(ready.getSendStartedAt()).isNull();
        assertThat(ready.getSentAt()).isNull();

        at("07:59");
        runner.tick();
        assertThat(status()).isEqualTo(DailyRunStatus.READY);

        at("08:00");
        runner.tick();
        assertThat(steps.calls).last().isEqualTo("send@SENDING");
        DailyRun sent = today();
        assertThat(sent.getStatus()).isEqualTo(DailyRunStatus.SENT);
        assertThat(sent.getSendStartedAt()).isEqualTo(clock.instant());
        assertThat(sent.getSentAt()).isEqualTo(clock.instant());
        assertThat(sent.isSendInterrupted()).isFalse();
        assertThat(steps.alerts).isEmpty();
    }

    @Test
    void 과거_성공_스냅샷이_없는_첫_성공_수집한_날도_SENT까지_가고_BASELINE은_없다() {
        assertThat(jdbc.queryForObject("select count(*) from trending_snapshot where period = 'DAILY'", Integer.class))
                .isZero();
        assertThat(Arrays.stream(DailyRunStatus.values()).map(Enum::name)).doesNotContain("BASELINE");

        at("05:00");
        runner.tick();
        at("08:04");
        runner.tick();

        assertThat(status()).isEqualTo(DailyRunStatus.SENT);
        assertThat(steps.steps()).containsExactly("collect", "select", "detail", "analyze", "prepare", "send");
    }

    @Test
    void tick을_여러_번_불러도_각_단계는_하루_1번만_실행된다() {
        for (String time :
                List.of("04:59", "05:03", "05:03", "05:04", "06:00", "07:50", "08:00", "08:01", "08:05", "09:00")) {
            at(time);
            runner.tick();
            runner.tick();
        }
        assertThat(steps.steps()).containsExactly("collect", "select", "detail", "analyze", "prepare", "send");
        assertThat(status()).isEqualTo(DailyRunStatus.SENT);
        assertThat(steps.alerts).isEmpty();
    }

    @Test
    void _05시_전에는_아무것도_하지_않는다() {
        at("04:59");
        runner.tick();
        assertThat(runs.findByRunDate(TODAY)).isEmpty();
        assertThat(steps.calls).isEmpty();
    }

    // ── 수집 ─────────────────────────────────────────────────────────

    @Test
    void _05시05분까지_수집을_시작하지_못하면_MISSED와_알림_1통() {
        at("05:05");
        runner.tick();
        runner.tick();
        at("09:00");
        runner.tick();

        assertThat(status()).isEqualTo(DailyRunStatus.MISSED);
        assertThat(steps.calls).isEmpty();
        assertThat(steps.alertTypes).containsExactly(AlertType.COLLECT_MISSED);
    }

    @Test
    void 수집이_실패하면_COLLECT_FAILED와_알림_1통이고_이후_단계는_불리지_않는다() {
        steps.collectResult = CollectStep.Result.FAILED;
        at("05:01");
        runner.tick();
        runner.tick();
        at("08:00");
        runner.tick();
        at("08:05");
        runner.tick();

        assertThat(status()).isEqualTo(DailyRunStatus.COLLECT_FAILED);
        assertThat(steps.steps()).containsExactly("collect");
        assertThat(steps.alertTypes).containsExactly(AlertType.COLLECT_FAILED);
    }

    @Test
    void 수집_단계가_예외를_던지면_재시도하지_않고_COLLECT_FAILED() {
        steps.onNext("collect", () -> {
            throw new IllegalStateException("db");
        });
        at("05:01");
        runner.tick();
        runner.tick();

        assertThat(status()).isEqualTo(DailyRunStatus.COLLECT_FAILED);
        assertThat(steps.steps()).containsExactly("collect");
        assertThat(steps.alertTypes).containsExactly(AlertType.COLLECT_FAILED);
    }

    // ── 재시작·중단 ──────────────────────────────────────────────────

    @Test
    void AnalyzeStep이_끝나고_PrepareStep_전에_멈췄다가_다시_시작하면_AnalyzeStep부터_다시_불린다() {
        steps.onNext("prepare", () -> {
            throw new CancellationException("앱 종료");
        });
        at("05:02");
        runner.tick();
        assertThat(status()).isEqualTo(DailyRunStatus.ANALYZING);

        at("05:30");
        runner.tick(); // 다시 시작한 뒤의 tick
        assertThat(steps.calls)
                .containsExactly(
                        "collect@COLLECTING",
                        "select@SELECTING",
                        "detail@FETCHING_DETAIL",
                        "analyze@ANALYZING",
                        "prepare@ANALYZING",
                        "analyze@ANALYZING",
                        "prepare@ANALYZING");
        assertThat(status()).isEqualTo(DailyRunStatus.READY);
        assertThat(steps.alerts).isEmpty();
    }

    @Test
    void AnalyzeStep이_CancellationException을_던지면_ANALYZING_그대로이고_다음_tick에서_다시_불린다() {
        steps.onNext("analyze", () -> {
            throw new CancellationException("인터럽트");
        });
        at("05:02");
        runner.tick();
        assertThat(status()).isEqualTo(DailyRunStatus.ANALYZING);
        assertThat(steps.steps()).containsExactly("collect", "select", "detail", "analyze");
        assertThat(steps.alerts).isEmpty();

        at("05:03");
        runner.tick();
        assertThat(steps.steps()).containsExactly("collect", "select", "detail", "analyze", "analyze", "prepare");
        assertThat(status()).isEqualTo(DailyRunStatus.READY);
    }

    @Test
    void DetailStep이_다른_예외를_던지면_상태가_그대로이고_단계_실패_알림_1통_뒤_다음_tick에_다시_불린다() {
        steps.onNext("detail", () -> {
            throw new IllegalStateException("일시 오류");
        });
        at("05:02");
        runner.tick();
        assertThat(status()).isEqualTo(DailyRunStatus.FETCHING_DETAIL);
        assertThat(steps.alertTypes).containsExactly(AlertType.STEP_FAILED); // BE-031

        runner.tick();
        assertThat(steps.steps()).containsExactly("collect", "select", "detail", "detail", "analyze", "prepare");
        assertThat(status()).isEqualTo(DailyRunStatus.READY);
    }

    @Test
    void SENDING에서_앱을_다시_시작하면_발송_단계를_다시_부르지_않고_SENT_중단_표시와_알림_1통() {
        DailyRun run = transitions.createCollecting(TODAY, clock.instant());
        jdbc.update("update daily_run set status = 'SENDING' where id = ?", run.getId());

        at("08:02");
        runner.finishStuckSends(); // 앱 시작
        runner.finishStuckSends();
        runner.tick();

        DailyRun done = today();
        assertThat(done.getStatus()).isEqualTo(DailyRunStatus.SENT);
        assertThat(done.isSendInterrupted()).isTrue();
        assertThat(done.getSentAt()).isEqualTo(clock.instant());
        assertThat(steps.calls).isEmpty();
        assertThat(steps.alertTypes).containsExactly(AlertType.SEND_INTERRUPTED);
    }

    @Test
    void 어제_행이_SENDING인_채로_다음_날_앱을_시작해도_중단_처리한다() {
        LocalDate yesterday = TODAY.minusDays(1);
        DailyRun run = transitions.createCollecting(yesterday, clock.instant());
        jdbc.update("update daily_run set status = 'SENDING' where id = ?", run.getId());

        at("03:00");
        runner.finishStuckSends();

        DailyRun done = runs.findByRunDate(yesterday).orElseThrow();
        assertThat(done.getStatus()).isEqualTo(DailyRunStatus.SENT);
        assertThat(done.isSendInterrupted()).isTrue();
        assertThat(steps.calls).isEmpty();
        assertThat(steps.alerts).singleElement().asString().startsWith("SEND_INTERRUPTED " + yesterday);
    }

    @Test
    void tick은_멈춘_SENDING인_날의_발송_단계를_다시_부르지_않고_중단으로_끝낸다() {
        DailyRun run = transitions.createCollecting(TODAY, clock.instant());
        jdbc.update("update daily_run set status = 'SENDING' where id = ?", run.getId());
        at("08:01");
        runner.tick();
        at("08:06");
        runner.tick();
        assertThat(status()).isEqualTo(DailyRunStatus.SENT);
        assertThat(today().isSendInterrupted()).isTrue();
        assertThat(steps.calls).isEmpty();
        assertThat(steps.alertTypes).containsExactly(AlertType.SEND_INTERRUPTED);
    }

    @Test
    void 발송_단계가_예외로_끝나면_발송_도중_중단으로_끝낸다() {
        steps.onNext("send", () -> {
            throw new IllegalStateException("깨짐");
        });
        at("05:02");
        runner.tick();
        at("08:00");
        runner.tick();
        runner.tick();

        DailyRun done = today();
        assertThat(done.getStatus()).isEqualTo(DailyRunStatus.SENT);
        assertThat(done.isSendInterrupted()).isTrue();
        assertThat(steps.steps()).containsOnlyOnce("send");
        assertThat(steps.alertTypes).containsExactly(AlertType.SEND_INTERRUPTED);
    }

    // ── BE-113: 발송 끝내기 ───────────────────────────────────────────

    /** {@code run}에 상태마다 구독자 1명씩 발송 행을 만든다. */
    private void deliveries(DailyRun run, DeliveryStatus... statuses) {
        tx.executeWithoutResult(s -> {
            DailyRun managed = runs.findById(run.getId()).orElseThrow();
            for (int i = 0; i < statuses.length; i++) {
                String email = "s" + i + "-" + run.getRunDate() + "@example.com";
                Subscriber subscriber = subscribers.save(new Subscriber(email, "unsub-" + email, clock.instant()));
                DeliveryBuilder.forSubscriber(managed, subscriber, clock.instant())
                        .status(statuses[i])
                        .save(em);
            }
        });
    }

    private DailyRun stuckSending(LocalDate date, DeliveryStatus... statuses) {
        DailyRun run = transitions.createCollecting(date, clock.instant());
        jdbc.update("update daily_run set status = 'SENDING' where id = ?", run.getId());
        deliveries(run, statuses);
        return run;
    }

    /** 발송 끝내기가 DB 오류로 실패하게 한다: {@code SENT}로 바꾸는 갱신이 제약에 걸린다. */
    private void failFinish() {
        jdbc.execute("alter table daily_run add constraint test_finish_fails check (status <> 'SENT') not valid");
    }

    private void restoreFinish() {
        jdbc.execute("alter table daily_run drop constraint if exists test_finish_fails");
    }

    private void assertFinished(LocalDate date, boolean interrupted) {
        DailyRun done = runs.findByRunDate(date).orElseThrow();
        assertThat(done.getStatus()).isEqualTo(DailyRunStatus.SENT);
        assertThat(done.isSendInterrupted()).isEqualTo(interrupted);
        assertThat(done.getSentAt()).isEqualTo(clock.instant());
    }

    @Test
    void 메일을_다_보낸_뒤_끝내기가_DB_오류로_실패하면_다음_tick에_정상_SENT이고_발송_실패_알림만_1통이다() {
        at("05:02");
        runner.tick();
        steps.onNext("send", () -> deliveries(today(), DeliveryStatus.SENT, DeliveryStatus.FAILED));
        failFinish();
        at("08:00");
        runner.tick();
        assertThat(status()).isEqualTo(DailyRunStatus.SENDING);
        assertThat(steps.alerts).isEmpty();

        restoreFinish();
        at("08:01");
        runner.tick();
        runner.tick();

        assertFinished(TODAY, false);
        assertThat(steps.steps()).containsOnlyOnce("send");
        assertThat(steps.alertTypes).containsExactly(AlertType.SEND_FAILED);
    }

    @Test
    void 활성_구독자가_0명이라_발송_행이_없는_날도_끝내기가_실패하면_다음_tick에_정상_SENT이다() {
        at("05:02");
        runner.tick();
        failFinish();
        at("08:00");
        runner.tick();
        at("08:01");
        runner.tick(); // 끝내기가 또 실패해도 기억은 남는다
        assertThat(status()).isEqualTo(DailyRunStatus.SENDING);

        restoreFinish();
        at("08:06");
        runner.tick();

        assertFinished(TODAY, false);
        assertThat(steps.steps()).containsOnlyOnce("send");
        assertThat(steps.alerts).isEmpty();
    }

    @Test
    void 예외_없이_끝난_발송의_기억은_다른_날짜의_멈춘_발송에_쓰이지_않는다() {
        LocalDate yesterday = TODAY.minusDays(1);
        at("05:02");
        runner.tick();
        failFinish();
        at("08:00");
        runner.tick();
        stuckSending(yesterday);

        restoreFinish();
        at("08:01");
        runner.tick();

        assertFinished(TODAY, false);
        assertFinished(yesterday, true);
        assertThat(steps.alerts).singleElement().asString().startsWith("SEND_INTERRUPTED " + yesterday);
    }

    @Test
    void 다시_연_날의_발송이_도중에_멈추면_앞_발송의_기억으로_정상_처리하지_않는다() {
        at("05:02");
        runner.tick();
        failFinish();
        at("08:00");
        runner.tick(); // 예외 없이 끝났고 끝내기만 실패
        restoreFinish();
        jdbc.update("update daily_run set status = 'READY' where run_date = ?", TODAY);
        steps.onNext("send", () -> {
            throw new CancellationException("앱 종료");
        });
        at("08:01");
        runner.tick();
        assertThat(status()).isEqualTo(DailyRunStatus.SENDING);

        at("08:02");
        runner.tick();

        assertFinished(TODAY, true);
        assertThat(steps.alertTypes).containsExactly(AlertType.SEND_INTERRUPTED);
    }

    @Test
    void 앱이_뜰_때_SENDING인_날의_발송_행이_모두_보냄_실패면_오늘도_어제도_정상_SENT이고_실패가_있는_날만_발송_실패_알림이_간다() {
        at("08:02");
        stuckSending(TODAY, DeliveryStatus.SENT, DeliveryStatus.FAILED);
        stuckSending(TODAY.minusDays(1), DeliveryStatus.SENT);

        restartedRunner().tick();

        assertFinished(TODAY, false);
        assertFinished(TODAY.minusDays(1), false);
        assertThat(steps.calls).isEmpty();
        assertThat(steps.alerts).singleElement().asString().startsWith("SEND_FAILED " + TODAY);
    }

    @ParameterizedTest
    @EnumSource(
            value = DeliveryStatus.class,
            names = {"PENDING", "SENDING"})
    void 앱이_뜰_때_대기나_보내는_중_행이_1개라도_남았으면_오늘도_어제도_중단이고_알림은_날마다_1통이다(DeliveryStatus left) {
        at("08:02");
        stuckSending(TODAY, DeliveryStatus.SENT, left);
        stuckSending(TODAY.minusDays(1), DeliveryStatus.SENT, left);

        DailyBatchRunner restarted = restartedRunner();
        restarted.tick();
        restarted.tick();

        assertFinished(TODAY, true);
        assertFinished(TODAY.minusDays(1), true);
        assertThat(steps.calls).isEmpty();
        assertThat(steps.alertTypes).containsExactly(AlertType.SEND_INTERRUPTED, AlertType.SEND_INTERRUPTED);
    }

    @Test
    void 발송_단계가_예외로_끝나도_발송_행이_모두_보냄_실패면_정상_SENT이고_중단이_아니라_발송_실패_알림이_간다() {
        at("05:02");
        runner.tick();
        steps.onNext("send", () -> {
            deliveries(today(), DeliveryStatus.SENT, DeliveryStatus.FAILED);
            throw new IllegalStateException("깨짐");
        });
        at("08:00");
        runner.tick();

        assertFinished(TODAY, false);
        assertThat(steps.alertTypes).containsExactly(AlertType.SEND_FAILED);
    }

    @Test
    void 발송_단계가_도는_동안_tick이_여러_번_돌아도_SENDING을_끝내지_않는다() {
        at("05:02");
        runner.tick();
        List<DailyRunStatus> seen = new ArrayList<>();
        steps.onNext("send", () -> {
            deliveries(today(), DeliveryStatus.SENT);
            for (String time : List.of("08:01", "08:05", "09:00")) {
                at(time);
                runner.tick();
                seen.add(status());
            }
        });
        at("08:00");
        runner.tick();

        assertThat(seen).hasSize(3).containsOnly(DailyRunStatus.SENDING);
        assertFinished(TODAY, false);
        assertThat(steps.steps()).containsOnlyOnce("send");
        assertThat(steps.alerts).isEmpty();
    }

    @Test
    void 같은_날의_발송_끝내기를_두_번_부르면_두_번째는_NOT_SENDING이고_처음_결과가_그대로다() {
        at("08:02");
        DailyRun run = stuckSending(TODAY, DeliveryStatus.SENT, DeliveryStatus.PENDING);

        assertThat(transitions.finishSend(run.getId(), false, clock.instant()).finish())
                .isEqualTo(SendFinish.INTERRUPTED);
        assertThat(transitions.finishSend(run.getId(), true, clock.instant().plusSeconds(60)))
                .isEqualTo(SendReport.NOT_SENDING);

        assertFinished(TODAY, true);
    }

    @Test
    void 다른_날짜가_잠겨_있어도_오늘의_멈춘_발송은_끝난다() {
        LocalDate yesterday = TODAY.minusDays(1);
        at("08:02");
        stuckSending(yesterday, DeliveryStatus.PENDING);
        stuckSending(TODAY, DeliveryStatus.PENDING);
        assertThat(runner.tryLock(yesterday, LockOwner.ADMIN_BATCH)).isTrue();
        try {
            runner.finishStuckSends();
        } finally {
            runner.unlock(yesterday, LockOwner.ADMIN_BATCH);
        }

        assertFinished(TODAY, true);
        assertThat(runs.findByRunDate(yesterday).orElseThrow().getStatus()).isEqualTo(DailyRunStatus.SENDING);
        assertThat(steps.alerts).singleElement().asString().startsWith("SEND_INTERRUPTED " + TODAY);
    }

    @Test
    void 중단인_날의_끝내기가_실패하는_동안은_알림이_없고_성공한_tick에_1통만_간다() {
        at("08:02");
        stuckSending(TODAY, DeliveryStatus.SENT, DeliveryStatus.PENDING);
        failFinish();
        runner.tick();
        runner.tick();
        assertThat(status()).isEqualTo(DailyRunStatus.SENDING);
        assertThat(steps.alerts).isEmpty();

        restoreFinish();
        runner.tick();
        runner.tick();

        assertFinished(TODAY, true);
        assertThat(steps.alertTypes).containsExactly(AlertType.SEND_INTERRUPTED);
    }

    // ── BE-114: 발송 결과 알림 ─────────────────────────────────────────

    /** 오늘 발송 행을 구독자마다 하나씩 만든다. {@code null}은 보냄, 나머지는 그 이유로 실패. 구독자 번호를 순서대로 돌려준다. */
    private List<Long> sentOrFailed(@Nullable String... reasons) {
        List<Long> ids = new ArrayList<>();
        tx.executeWithoutResult(s -> {
            DailyRun managed = today();
            for (int i = 0; i < reasons.length; i++) {
                String email = "r" + i + "@example.com";
                Subscriber subscriber = subscribers.save(new Subscriber(email, "unsub-" + email, clock.instant()));
                ids.add(subscriber.getId());
                DeliveryBuilder.forSubscriber(managed, subscriber, clock.instant())
                        .status(reasons[i] == null ? DeliveryStatus.SENT : DeliveryStatus.FAILED)
                        .failureReason(reasons[i])
                        .save(em);
            }
        });
        return ids;
    }

    /** 08:00 발송이 {@code reasons}대로 끝난 하루. 구독자 번호를 순서대로 돌려준다. */
    private List<Long> sendDay(@Nullable String... reasons) {
        List<Long> ids = new ArrayList<>();
        at("05:02");
        runner.tick();
        steps.onNext("send", () -> ids.addAll(sentOrFailed(reasons)));
        at("08:00");
        runner.tick();
        at("08:01");
        runner.tick();
        assertFinishedAt(LocalTime.of(8, 0));
        return ids;
    }

    private void assertFinishedAt(LocalTime time) {
        clock.set(TODAY, time);
        assertFinished(TODAY, false);
    }

    @Test
    void 다섯_명_중_2명이_같은_이유로_실패하면_발송_실패_알림_1통에_수와_번호와_이유가_있고_주소는_없다() {
        List<Long> ids = sendDay(null, "깨짐", null, "깨짐", null);

        assertThat(steps.alerts)
                .containsExactly(
                        "SEND_FAILED " + TODAY + " 보냄 3통, 실패 2통.\n\n구독자 " + ids.get(1) + ", " + ids.get(3) + ": 깨짐");
        assertThat(steps.alerts.getFirst()).doesNotContain("@");
    }

    @Test
    void 실패가_0통이면_알림이_없다() {
        sendDay(null, null);

        assertThat(steps.alerts).isEmpty();
    }

    @Test
    void 스물다섯_명이_실패하면_20명의_번호와_외_5명이_있고_DB에는_25명의_이유가_모두_있다() {
        String[] reasons = new String[25];
        Arrays.setAll(reasons, i -> "이유" + i);

        List<Long> ids = sendDay(reasons);

        String alert = steps.alerts.getFirst();
        for (int i = 0; i < 25; i++) {
            String line = "\n구독자 " + ids.get(i) + ": 이유" + i + "\n";
            if (i < 20) {
                assertThat(alert).contains(line);
            } else {
                assertThat(alert).doesNotContain(line);
            }
        }
        assertThat(alert).endsWith("\n외 5명");
        assertThat(jdbc.queryForList("select failure_reason from delivery order by id", String.class))
                .containsExactly(reasons);
    }

    @Test
    void 한도를_넘은_날은_메일_한도_초과_알림만_1통이고_정상_끝이다() {
        String quota = SendQuota.DAILY.failureReason();
        List<Long> ids = sendDay(null, "깨짐", null, quota, quota, quota);

        assertThat(steps.alerts)
                .containsExactly("MAIL_QUOTA_EXCEEDED " + TODAY
                        + " Resend의 하루 발송 한도를 넘어 남은 발송을 멈췄습니다. 보냄 2통, 한도 때문에 못 보냄 3통. 다른 이유로 실패 1통.\n\n구독자 "
                        + ids.get(1)
                        + ": 깨짐\n못 보낸 메일은 다시 보내지 않고, 다음 날은 평소대로 시도합니다. Resend 요금제를 확인해 주세요.");
    }

    @Test
    void 중단된_날은_발송_중단_1통에_네_가지_수와_실패_목록이_있다() {
        at("08:02");
        DailyRun run = stuckSending(TODAY, DeliveryStatus.SENT, DeliveryStatus.SENDING, DeliveryStatus.PENDING);
        List<Long> ids = sentOrFailed("깨짐");
        assertThat(run.getRunDate()).isEqualTo(TODAY);

        runner.tick();
        runner.tick();

        assertThat(steps.alerts)
                .containsExactly("SEND_INTERRUPTED " + TODAY
                        + " 발송이 끝까지 진행되지 못했습니다(앱 종료 또는 오류). 보냄 1통, 실패 1통, 결과를 모름 1통, 보내지 않음 1통. 남은 구독자에게는 그날 보내지 않습니다.\n\n구독자 "
                        + ids.getFirst() + ": 깨짐");
    }

    @Test
    void 미리보기_메일이_실패하면_운영자로_적힌다() {
        at("08:02");
        DailyRun run = stuckSending(TODAY);
        tx.executeWithoutResult(
                s -> DeliveryBuilder.forOperator(runs.findById(run.getId()).orElseThrow(), clock.instant())
                        .status(DeliveryStatus.FAILED)
                        .failureReason("깨짐")
                        .save(em));

        runner.tick();

        assertThat(steps.alerts).containsExactly("SEND_FAILED " + TODAY + " 보냄 0통, 실패 1통.\n\n운영자: 깨짐");
    }

    @Test
    void 알림_보내기가_실패해도_그날_상태와_발송_행은_같고_다시_보내지_않는다() {
        steps.alertFailure = new IllegalStateException("디스코드 오류");

        sendDay(null, "깨짐");

        assertThat(steps.alertTypes).containsExactly(AlertType.SEND_FAILED);
        assertThat(jdbc.queryForList("select status from delivery order by id", String.class))
                .containsExactly("SENT", "FAILED");
    }

    @Test
    void 발송_결과_알림은_끝내기가_커밋된_뒤에_나간다() {
        at("08:02");
        stuckSending(TODAY, DeliveryStatus.FAILED);
        List<String> seen = new ArrayList<>();
        OperatorAlertPort port = new OperatorAlertPort() {
            @Override
            public void sendAlert(AlertType type, LocalDate date, String message) {
                seen.add(type + " " + status() + " 트랜잭션 "
                        + TransactionSynchronizationManager.isActualTransactionActive());
            }

            @Override
            public void checkConnection() {}
        };
        new DailyBatchRunner(
                        context.getBean(DailySteps.class),
                        transitions,
                        new DailyRunAlerts(port, context.getBean(RunAlertRepository.class), clock),
                        introductions,
                        context.getBean(BatchTimeRules.class),
                        context.getBean(BatchStartCheck.class),
                        context.getBean(DailyOpsStats.class))
                .finishStuckSends();

        assertThat(seen).containsExactly("SEND_FAILED SENT 트랜잭션 false");
    }

    // ── BE-149: 하루 운영 숫자의 발송 실패 (F-061) ─────────────────────

    private List<String> opsStats() {
        return jdbc.queryForList(
                "select stat_date || ' ' || send_failures from daily_ops_stat order by stat_date", String.class);
    }

    @Test
    void 발송이_끝나면_실패_수가_적히고_그_뒤_실패한_구독자가_지워져도_그대로다() {
        at("08:02");
        stuckSending(TODAY, DeliveryStatus.SENT, DeliveryStatus.FAILED, DeliveryStatus.FAILED);

        runner.finishStuckSends();
        assertThat(opsStats()).containsExactly(TODAY + " 2");

        subscribers.deleteAll();
        runner.finishStuckSends();
        assertThat(opsStats()).containsExactly(TODAY + " 2");
    }

    @Test
    void 실패가_없으면_발송_실패는_0이다() {
        at("08:02");
        stuckSending(TODAY, DeliveryStatus.SENT);

        runner.finishStuckSends();

        assertThat(opsStats()).containsExactly(TODAY + " 0");
    }

    @Test
    void 지난_날짜의_발송이_끝나면_행이_있을_때만_고치고_없으면_만들지_않는다() {
        at("08:02");
        LocalDate recorded = TODAY.minusDays(1);
        LocalDate unrecorded = TODAY.minusDays(2);
        jdbc.update("insert into daily_ops_stat (stat_date, send_failures) values (?, 0)", recorded);
        stuckSending(recorded, DeliveryStatus.FAILED);
        stuckSending(unrecorded, DeliveryStatus.FAILED);

        runner.finishStuckSends();

        assertThat(runs.findByRunDate(unrecorded).orElseThrow().getStatus()).isEqualTo(DailyRunStatus.SENT);
        assertThat(opsStats()).containsExactly(recorded + " 1");
    }

    @Test
    void 숫자를_쓰지_못해도_발송_끝내기와_알림은_전과_같다() {
        at("08:02");
        stuckSending(TODAY, DeliveryStatus.SENT, DeliveryStatus.FAILED);
        jdbc.execute("alter table daily_ops_stat add constraint test_ops_stat_fails check (stat_date is null)");
        try {
            runner.finishStuckSends();
        } finally {
            jdbc.execute("alter table daily_ops_stat drop constraint test_ops_stat_fails");
        }

        assertFinished(TODAY, false);
        assertThat(steps.alertTypes).containsExactly(AlertType.SEND_FAILED);
        assertThat(opsStats()).isEmpty();
    }

    // ── 08:05 발송 놓침 ──────────────────────────────────────────────

    @Test
    void _08시05분에_FETCHING_DETAIL이면_SEND_MISSED와_알림_1통이고_그_뒤_단계_결과로_상태가_바뀌지_않는다() {
        // 상세 수집이 도는 사이에 08:05가 되고 다른 스레드의 tick이 시각 규칙을 본다
        steps.onNext("detail", () -> {
            at("08:05");
            runner.checkClock();
        });
        at("05:02");
        runner.tick();

        assertThat(status()).isEqualTo(DailyRunStatus.SEND_MISSED);
        assertThat(steps.steps()).containsExactly("collect", "select", "detail");
        assertThat(steps.alertTypes).containsExactly(AlertType.SEND_MISSED);
        assertThat(steps.alerts.getFirst()).contains("FETCHING_DETAIL");

        runner.tick();
        at("09:00");
        runner.tick();
        assertThat(status()).isEqualTo(DailyRunStatus.SEND_MISSED);
        assertThat(steps.steps()).containsExactly("collect", "select", "detail");
        assertThat(steps.alertTypes).hasSize(1);
    }

    @Test
    void _08시05분에_READY가_아니면_SEND_MISSED와_알림() {
        steps.onNext("analyze", () -> {
            throw new CancellationException("앱 종료");
        });
        at("05:02");
        runner.tick();
        assertThat(status()).isEqualTo(DailyRunStatus.ANALYZING);

        at("08:05"); // 다시 시작했을 때는 이미 08:05
        runner.tick();
        assertThat(status()).isEqualTo(DailyRunStatus.SEND_MISSED);
        assertThat(steps.steps()).containsExactly("collect", "select", "detail", "analyze");
        assertThat(steps.alertTypes).containsExactly(AlertType.SEND_MISSED);
    }

    @Test
    void _08시05분에_COLLECTING이면_SEND_MISSED와_알림_1통() {
        steps.onNext("collect", () -> {
            throw new CancellationException("앱 종료");
        });
        at("05:01");
        runner.tick();
        assertThat(status()).isEqualTo(DailyRunStatus.COLLECTING);

        at("08:05");
        runner.tick();
        runner.tick();
        assertThat(status()).isEqualTo(DailyRunStatus.SEND_MISSED);
        assertThat(steps.steps()).containsExactly("collect");
        assertThat(steps.alertTypes).containsExactly(AlertType.SEND_MISSED);
    }

    @Test
    void _08시05분까지_발송을_시작하지_못한_READY도_SEND_MISSED와_알림() {
        at("05:02");
        runner.tick();
        at("08:05"); // 08:00~08:04에 tick이 돌지 못함
        runner.tick();

        assertThat(status()).isEqualTo(DailyRunStatus.SEND_MISSED);
        assertThat(today().getSendStartedAt()).isNull();
        assertThat(steps.steps()).doesNotContain("send");
        assertThat(steps.alertTypes).containsExactly(AlertType.SEND_MISSED);
    }

    // ── 알림 ─────────────────────────────────────────────────────────

    @Test
    void 알림을_보내지_못해도_상태는_바뀌고_다시_보내지_않는다() {
        steps.alertFailure = new RuntimeException("메일 서버 오류");
        at("05:05");
        assertThatCode(runner::tick).doesNotThrowAnyException();
        runner.tick();

        assertThat(status()).isEqualTo(DailyRunStatus.MISSED);
        assertThat(steps.alertTypes).containsExactly(AlertType.COLLECT_MISSED);
    }

    // ── 관리용 명령 (시각 규칙 없음) ─────────────────────────────────

    @Test
    void 날짜를_지정해_시각과_상관없이_그날_daily_run으로_끝까지_돈다() {
        LocalDate past = LocalDate.of(2026, 11, 20);
        at("15:00");

        assertThat(runner.runDay(past)).isEqualTo(DailyRunStatus.SENT);

        DailyRun run = runs.findByRunDate(past).orElseThrow();
        assertThat(run.getStatus()).isEqualTo(DailyRunStatus.SENT);
        assertThat(run.getReadyAt()).isNotNull();
        assertThat(run.getSendStartedAt()).isNotNull();
        assertThat(run.getSentAt()).isNotNull();
        assertThat(runs.findByRunDate(TODAY)).isEmpty();
        assertThat(steps.calls)
                .containsExactly(
                        "collect@COLLECTING",
                        "select@SELECTING",
                        "detail@FETCHING_DETAIL",
                        "analyze@ANALYZING",
                        "prepare@ANALYZING",
                        "send@SENDING");

        // 이미 끝난 날은 다시 돌지 않는다
        assertThat(runner.runDay(past)).isEqualTo(DailyRunStatus.SENT);
        assertThat(steps.calls).hasSize(6);
    }

    // ── BE-031: 단계 첫 실패 알림·반복 실패 로그 요약 ─────────────────────

    @Test
    void FETCHING_DETAIL이_tick마다_3번_연속_실패하면_알림_1통_error_1줄_warn_2줄이다() {
        DailyBatchRunner runner = restartedRunner(); // 실패 횟수는 메모리라 다른 테스트와 나누지 않는다
        for (int i = 0; i < 3; i++) {
            steps.onNext("detail", () -> {
                throw new IllegalStateException("비밀이 담긴 외부 메시지");
            });
        }
        for (String time : List.of("05:02", "05:03", "05:04")) {
            at(time);
            runner.tick();
        }

        assertThat(status()).isEqualTo(DailyRunStatus.FETCHING_DETAIL);
        assertThat(steps.alertTypes).containsExactly(AlertType.STEP_FAILED);
        assertThat(steps.alerts.getFirst())
                .isEqualTo("STEP_FAILED 2026-12-01 FETCHING_DETAIL 단계가 실패했습니다"
                        + " (IllegalStateException). 상태를 그대로 두고 다음 tick에서 다시 시도합니다."
                        + " 08:05까지 발송을 시작하지 못하면 발송 놓침 알림이 갑니다.");
        assertThat(steps.alerts.getFirst()).doesNotContain("비밀이 담긴 외부 메시지");
        assertThat(runAlertKeys()).containsExactly("STEP_FAILED:FETCHING_DETAIL");

        List<ILoggingEvent> failures = stepFailureLogs();
        assertThat(failures).hasSize(3);
        assertThat(failures.get(0).getLevel()).isEqualTo(Level.ERROR);
        assertThat(failures.get(0).getThrowableProxy()).isNotNull(); // 스택 포함
        assertThat(failures.subList(1, 3)).allSatisfy(e -> {
            assertThat(e.getLevel()).isEqualTo(Level.WARN);
            assertThat(e.getThrowableProxy()).isNull(); // 스택 없음
        });
        assertThat(failures.get(1).getFormattedMessage())
                .isEqualTo("2026-12-01 FETCHING_DETAIL 단계 실패 2번째 (IllegalStateException)");
        assertThat(failures.get(2).getFormattedMessage())
                .isEqualTo("2026-12-01 FETCHING_DETAIL 단계 실패 3번째 (IllegalStateException)");
    }

    @Test
    void 앱을_다시_시작한_뒤_같은_날_같은_단계가_또_실패해도_알림은_가지_않고_다른_단계_실패는_1통_더_간다() {
        DailyBatchRunner runner = restartedRunner(); // 실패 횟수는 메모리라 다른 테스트와 나누지 않는다
        steps.onNext("detail", () -> {
            throw new IllegalStateException("일시 오류");
        });
        at("05:02");
        runner.tick();
        assertThat(steps.alertTypes).containsExactly(AlertType.STEP_FAILED);

        DailyBatchRunner restarted = restartedRunner();
        steps.onNext("detail", () -> {
            throw new IllegalStateException("또 오류");
        });
        steps.onNext("analyze", () -> {
            throw new IllegalArgumentException("분석 오류");
        });
        at("05:10");
        restarted.tick(); // detail 실패: 알림 없음
        assertThat(steps.alertTypes).containsExactly(AlertType.STEP_FAILED);
        // 횟수는 메모리라 다시 시작하면 처음부터 센다: 다시 error(스택 포함)
        assertThat(stepFailureLogs()).extracting(ILoggingEvent::getLevel).containsExactly(Level.ERROR, Level.ERROR);

        at("05:11");
        restarted.tick(); // detail 성공 → ANALYZING에서 analyze 실패: 그 단계 알림 1통
        assertThat(status()).isEqualTo(DailyRunStatus.ANALYZING);
        assertThat(steps.alertTypes).containsExactly(AlertType.STEP_FAILED, AlertType.STEP_FAILED);
        assertThat(steps.alerts.get(1)).contains("ANALYZING 단계가 실패했습니다 (IllegalArgumentException)");
        assertThat(runAlertKeys()).containsExactlyInAnyOrder("STEP_FAILED:FETCHING_DETAIL", "STEP_FAILED:ANALYZING");

        at("05:12");
        restarted.tick(); // 이번엔 성공
        assertThat(status()).isEqualTo(DailyRunStatus.READY);
        assertThat(steps.alertTypes).hasSize(2);
    }

    @Test
    void 선별_단계와_메일_준비_단계의_실패도_단계_실패_알림이다() {
        steps.onNext("select", () -> {
            throw new IllegalStateException("선별 오류");
        });
        at("05:02");
        runner.tick();
        steps.onNext("prepare", () -> {
            throw new IllegalStateException("준비 오류");
        });
        runner.tick();

        assertThat(status()).isEqualTo(DailyRunStatus.ANALYZING);
        assertThat(steps.alertTypes).containsExactly(AlertType.STEP_FAILED, AlertType.STEP_FAILED);
        assertThat(runAlertKeys()).containsExactlyInAnyOrder("STEP_FAILED:SELECTING", "STEP_FAILED:ANALYZING");
    }

    @Test
    void 단계가_CancellationException으로_끝나면_단계_실패_알림이_가지_않는다() {
        steps.onNext("detail", () -> {
            throw new CancellationException("앱 종료");
        });
        steps.onNext("analyze", () -> {
            throw new CancellationException("앱 종료");
        });
        at("05:02");
        runner.tick();
        runner.tick();

        assertThat(status()).isEqualTo(DailyRunStatus.ANALYZING);
        assertThat(steps.alerts).isEmpty();
        assertThat(runAlertKeys()).isEmpty();
        assertThat(stepFailureLogs()).isEmpty();
    }

    @Test
    void 단계_실패_알림_보내기에_실패해도_run_alert_행은_남고_그날_다시_보내지_않는다() {
        steps.alertFailure = new RuntimeException("디스코드 오류");
        steps.onNext("detail", () -> {
            throw new IllegalStateException("일시 오류");
        });
        steps.onNext("detail", () -> {
            throw new IllegalStateException("일시 오류");
        });
        at("05:02");
        assertThatCode(runner::tick).doesNotThrowAnyException();
        assertThatCode(restartedRunner()::tick).doesNotThrowAnyException();

        assertThat(steps.alertTypes).containsExactly(AlertType.STEP_FAILED); // 보내려고 한 것은 1번
        assertThat(runAlertKeys()).containsExactly("STEP_FAILED:FETCHING_DETAIL");
    }

    @Test
    void 소개가_없는_날은_전체_소개_0개_알림이_가지_않는다() {
        at("05:02");
        runner.tick();

        assertThat(status()).isEqualTo(DailyRunStatus.READY);
        assertThat(steps.alerts).isEmpty();
        assertThat(runAlertKeys()).isEmpty();
    }

    // ── BE-079: ALL_SHORT는 새로 들어온 레포만 본다 (02 §2.4) ─────────────

    /** 선별 단계에서 "구분:최종 분량" 목록대로 소개 행을 만든다. 순위는 목록 순서. */
    private void introsOnSelect(String... rows) {
        steps.onNext("select", () -> {
            DailyRun run = today();
            for (int i = 0; i < rows.length; i++) {
                String[] parts = rows[i].split(":", -1);
                EntryKind kind = EntryKind.valueOf(parts[0]);
                IntroVolume volume = IntroVolume.valueOf(parts[1]);
                Repo repo = repos.save(new Repo("owner", "repo" + i, TODAY, clock.instant()));
                IntroVolume planned = kind == EntryKind.STAYING ? IntroVolume.LINE : IntroVolume.FULL;
                Introduction intro = new Introduction(run, repo, i + 1, planned, clock.instant());
                intro.recordEntry(kind, TODAY, null, null);
                if (volume == IntroVolume.SHORT) {
                    intro.downgradeToShort(ShortReason.AI_FAILED, AnalysisStatus.FAILED, clock.instant());
                }
                introductions.save(intro);
                if (intro.getVolume() != volume) {
                    jdbc.update("update introduction set volume = ? where id = ?", volume.name(), intro.getId());
                }
            }
        });
    }

    private static String[] rows(int count, String row) {
        String[] rows = new String[count];
        Arrays.fill(rows, row);
        return rows;
    }

    private static String[] concat(String[] a, String[] b) {
        String[] all = Arrays.copyOf(a, a.length + b.length);
        System.arraycopy(b, 0, all, a.length, b.length);
        return all;
    }

    @Test
    void 탑10이_모두_계속_있는_레포인_날은_ALL_SHORT_알림이_없다() {
        introsOnSelect(rows(10, "STAYING:LINE"));
        at("05:00");
        runner.tick();

        assertThat(status()).isEqualTo(DailyRunStatus.READY);
        assertThat(steps.alertTypes).doesNotContain(AlertType.ALL_SHORT);
        assertThat(runAlertKeys()).doesNotContain(DailyBatchRunner.ALL_SHORT_KEY);
    }

    @Test
    void 새로_들어온_레포_2개가_모두_짧은_소개면_계속_있는_레포_8개와_상관없이_알림_1통이다() {
        introsOnSelect(concat(new String[] {"FIRST:SHORT", "RETURNED:SHORT"}, rows(8, "STAYING:LINE")));
        at("05:00");
        runner.tick();

        assertThat(steps.alertTypes).containsExactly(AlertType.ALL_SHORT);
        assertThat(steps.alerts.getFirst()).contains("오늘 새로 들어온 저장소 2개가 모두 짧은 소개입니다.");
        assertThat(runAlertKeys()).containsExactly(DailyBatchRunner.ALL_SHORT_KEY);
    }

    @Test
    void 새로_들어온_레포_중_하나라도_전체_소개나_다시_돌아온_소개면_ALL_SHORT_알림이_없다() {
        introsOnSelect(concat(new String[] {"FIRST:SHORT", "RETURNED:RETURN"}, rows(8, "STAYING:LINE")));
        at("05:00");
        runner.tick();
        assertThat(steps.alertTypes).doesNotContain(AlertType.ALL_SHORT);

        steps.reset();
        new DatabaseCleaner(jdbc).clean();
        introsOnSelect(concat(new String[] {"FIRST:FULL", "RETURNED:SHORT"}, rows(8, "STAYING:LINE")));
        runner.tick();
        assertThat(steps.alertTypes).doesNotContain(AlertType.ALL_SHORT);
    }

    @Test
    void 첫날_처음_들어온_레포_10개가_모두_짧은_소개면_알림_1통이다() {
        introsOnSelect(rows(10, "FIRST:SHORT"));
        at("05:00");
        runner.tick();

        assertThat(steps.alertTypes).containsExactly(AlertType.ALL_SHORT);
        assertThat(steps.alerts.getFirst())
                .endsWith("오늘 새로 들어온 저장소 10개가 모두 짧은 소개입니다. 메일은 그대로 보냅니다."
                        + " Anthropic API 키·GitHub 토큰·AI 비용 한도를 확인해 주세요.");
    }
}
