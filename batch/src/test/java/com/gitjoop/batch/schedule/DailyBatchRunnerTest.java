package com.gitjoop.batch.schedule;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

import com.gitjoop.batch.collect.CollectStep;
import com.gitjoop.batch.schedule.FakeSteps.StepLog;
import com.gitjoop.core.run.DailyRun;
import com.gitjoop.core.run.DailyRunRepository;
import com.gitjoop.core.run.DailyRunStatus;
import com.gitjoop.core.testsupport.PostgresContainerConfiguration;
import com.gitjoop.core.testsupport.TestGitjoopProperties;
import com.gitjoop.core.view.AlertType;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.CancellationException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * BE-012 수용 기준: 고정 시계와 가짜 단계(상태를 바꾸지 않음)로 상태 전이·시각 규칙·운영자 알림을 실제 DB(postgres:18)에서 확인한다.
 * 가짜 단계는 불릴 때 {@code "단계@그때 상태"}를 남기므로, 기록이 곧 "단계가 끝날 때마다 상태가 다음 단계로 바뀐다"의 증거다.
 */
@SpringBootTest(classes = RunnerTestApplication.class, properties = {
        TestGitjoopProperties.PUBLIC_BASE_URL, TestGitjoopProperties.OPERATOR_ADDRESS,
        TestGitjoopProperties.FROM_ADDRESS, "spring.jpa.hibernate.ddl-auto=validate"})
@Import(PostgresContainerConfiguration.class)
class DailyBatchRunnerTest {

    static final LocalDate TODAY = LocalDate.of(2026, 12, 1);

    @Autowired DailyBatchRunner runner;
    @Autowired DailyRunTransitions transitions;
    @Autowired DailyRunRepository runs;
    @Autowired StepLog steps;
    @Autowired TestClock clock;
    @Autowired JdbcTemplate jdbc;

    @BeforeEach
    void clean() {
        jdbc.execute("truncate table delivery, introduction, release, repo_detail_snapshot, trending_entry,"
                + " trending_snapshot, repository, subscriber, daily_run restart identity cascade");
        steps.reset();
    }

    private void at(String time) {
        clock.set(TODAY, time);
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
        assertThat(steps.calls).containsExactly(
                "collect@COLLECTING", "select@SELECTING", "detail@FETCHING_DETAIL",
                "analyze@ANALYZING", "prepare@ANALYZING"); // READY는 AnalyzeStep → PrepareStep 다음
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
        assertThat(jdbc.queryForObject("select count(*) from trending_snapshot", Integer.class)).isZero();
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
        for (String time : List.of("04:59", "05:03", "05:03", "05:04", "06:00", "07:50", "08:00", "08:01", "08:05", "09:00")) {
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
        steps.onNext("collect", () -> { throw new IllegalStateException("db"); });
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
        steps.onNext("prepare", () -> { throw new CancellationException("앱 종료"); });
        at("05:02");
        runner.tick();
        assertThat(status()).isEqualTo(DailyRunStatus.ANALYZING);

        at("05:30");
        runner.tick(); // 다시 시작한 뒤의 tick
        assertThat(steps.calls).containsExactly(
                "collect@COLLECTING", "select@SELECTING", "detail@FETCHING_DETAIL",
                "analyze@ANALYZING", "prepare@ANALYZING",
                "analyze@ANALYZING", "prepare@ANALYZING");
        assertThat(status()).isEqualTo(DailyRunStatus.READY);
        assertThat(steps.alerts).isEmpty();
    }

    @Test
    void AnalyzeStep이_CancellationException을_던지면_ANALYZING_그대로이고_다음_tick에서_다시_불린다() {
        steps.onNext("analyze", () -> { throw new CancellationException("인터럽트"); });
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
    void DetailStep이_다른_예외를_던지면_상태가_그대로이고_알림_없이_다음_tick에_다시_불린다() {
        steps.onNext("detail", () -> { throw new IllegalStateException("일시 오류"); });
        at("05:02");
        runner.tick();
        assertThat(status()).isEqualTo(DailyRunStatus.FETCHING_DETAIL);
        assertThat(steps.alerts).isEmpty();

        runner.tick();
        assertThat(steps.steps()).containsExactly("collect", "select", "detail", "detail", "analyze", "prepare");
        assertThat(status()).isEqualTo(DailyRunStatus.READY);
    }

    @Test
    void SENDING에서_앱을_다시_시작하면_발송_단계를_다시_부르지_않고_SENT_중단_표시와_알림_1통() {
        DailyRun run = transitions.createCollecting(TODAY, clock.instant());
        jdbc.update("update daily_run set status = 'SENDING' where id = ?", run.getId());

        at("08:02");
        runner.recoverInterruptedSend(); // 앱 시작
        runner.recoverInterruptedSend();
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
        runner.recoverInterruptedSend();

        DailyRun done = runs.findByRunDate(yesterday).orElseThrow();
        assertThat(done.getStatus()).isEqualTo(DailyRunStatus.SENT);
        assertThat(done.isSendInterrupted()).isTrue();
        assertThat(steps.calls).isEmpty();
        assertThat(steps.alerts).singleElement().asString().startsWith("SEND_INTERRUPTED " + yesterday);
    }

    @Test
    void tick은_SENDING인_날의_발송_단계를_다시_부르지_않는다() {
        DailyRun run = transitions.createCollecting(TODAY, clock.instant());
        jdbc.update("update daily_run set status = 'SENDING' where id = ?", run.getId());
        at("08:01");
        runner.tick();
        at("08:06");
        runner.tick();
        assertThat(status()).isEqualTo(DailyRunStatus.SENDING);
        assertThat(steps.calls).isEmpty();
    }

    @Test
    void 발송_단계가_예외로_끝나면_발송_도중_중단으로_끝낸다() {
        steps.onNext("send", () -> { throw new IllegalStateException("깨짐"); });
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
        steps.onNext("analyze", () -> { throw new CancellationException("앱 종료"); });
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
        steps.onNext("collect", () -> { throw new CancellationException("앱 종료"); });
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
        assertThat(steps.calls).containsExactly(
                "collect@COLLECTING", "select@SELECTING", "detail@FETCHING_DETAIL",
                "analyze@ANALYZING", "prepare@ANALYZING", "send@SENDING");

        // 이미 끝난 날은 다시 돌지 않는다
        assertThat(runner.runDay(past)).isEqualTo(DailyRunStatus.SENT);
        assertThat(steps.calls).hasSize(6);
    }
}
