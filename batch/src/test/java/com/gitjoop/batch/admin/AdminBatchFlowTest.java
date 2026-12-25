package com.gitjoop.batch.admin;

import static org.assertj.core.api.Assertions.assertThat;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.gitjoop.batch.analyze.AnalysisPrompt;
import com.gitjoop.batch.schedule.DailyBatchRunner.LockOwner;
import com.gitjoop.core.config.GitjoopProperties;
import com.gitjoop.core.digest.DigestService;
import com.gitjoop.core.port.AdminPrompt;
import com.gitjoop.core.port.AlertType;
import com.gitjoop.core.port.BatchStartResult;
import com.gitjoop.core.port.PreviewResendResult;
import com.gitjoop.core.port.ReanalyzeResult;
import com.gitjoop.core.run.DailyRun;
import com.gitjoop.core.run.DailyRunStatus;
import com.gitjoop.core.view.RepoCardView;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * BE-040 수용 기준(동기 실행기, 가짜 외부 연동, 미리보기 모드 켜짐): 관리 배치 실행·끝난 날 다시 열기·07:50 마감·다시 분석·
 * 미리보기 다시 보내기·AI 입력. 미리보기 모드가 꺼진 경우는 {@link AdminBatchSubscriberFlowTest}.
 */
class AdminBatchFlowTest extends AdminFlowTestSupport {

    @Autowired
    DigestService digests;

    @Autowired
    GitjoopProperties properties;

    /** 지난 날짜를 관리 실행으로 보낸 날. 3위는 AI 실패 짧은 소개, 4위는 상세 수집 실패, 나머지는 전체 소개. */
    DailyRun sentDay() {
        llm.byRepo.put(AdminFakes.Trending.name(3), r -> AdminFakes.Llm.refusal());
        github.failing.add(AdminFakes.Trending.name(4));
        assertThat(admin.startDailyBatch(PAST)).isEqualTo(BatchStartResult.STARTED);
        assertThat(status(PAST)).isEqualTo(DailyRunStatus.SENT);
        llm.byRepo.clear();
        github.failing.clear();
        alerts.reset();
        return run(PAST);
    }

    Map<String, Object> intro(long runId, int rank) {
        return jdbc.queryForMap("select * from introduction where run_id = ? and rank = ?", runId, rank);
    }

    // ── 배치 실행 ────────────────────────────────────────────────────

    @Test
    void 행이_없는_지난_날짜를_실행하면_SENT까지_가고_미리보기_모드면_운영자_1통_구독자_0통이고_다시_실행하면_ALREADY_SENT다() {
        assertThat(admin.startDailyBatch(PAST)).isEqualTo(BatchStartResult.STARTED);

        DailyRun run = run(PAST);
        assertThat(run.getStatus()).isEqualTo(DailyRunStatus.SENT);
        assertThat(run.getPreview()).isTrue();
        assertThat(mail.recipients()).containsExactly(OPERATOR);
        assertThat(count("select count(*) from introduction where run_id = ? and final_volume = 'FULL'", run.getId()))
                .isEqualTo(10);
        // deadline-enabled 기본값 true이고 그날 07:50이 지났어도 관리 실행은 마감을 보지 않는다
        assertThat(count("select count(*) from introduction where analysis_status = 'DEADLINE_PASSED'"))
                .isZero();
        assertThat(admin.runningDates()).isEmpty();

        assertThat(admin.startDailyBatch(PAST)).isEqualTo(BatchStartResult.ALREADY_SENT);
        assertThat(mail.sent).hasSize(1);
        assertThat(trending.calls).hasValue(1);
    }

    @Test
    void 수집_실패한_날을_실행하면_실패_스냅샷을_지우고_새로_수집해_SENT까지_가고_다시_실패하면_알림이_1통_더_간다() {
        trending.fail = true;
        assertThat(admin.startDailyBatch(PAST)).isEqualTo(BatchStartResult.STARTED);
        assertThat(status(PAST)).isEqualTo(DailyRunStatus.COLLECT_FAILED);
        assertThat(count("select count(*) from trending_snapshot where period = 'DAILY' and success = false"))
                .isEqualTo(1);
        assertThat(alerts.types).containsExactly(AlertType.COLLECT_FAILED);

        assertThat(admin.startDailyBatch(PAST)).isEqualTo(BatchStartResult.STARTED); // 다시 실패
        assertThat(status(PAST)).isEqualTo(DailyRunStatus.COLLECT_FAILED);
        assertThat(alerts.types).containsExactly(AlertType.COLLECT_FAILED, AlertType.COLLECT_FAILED);
        assertThat(trending.calls).hasValue(2);

        trending.fail = false;
        assertThat(admin.startDailyBatch(PAST)).isEqualTo(BatchStartResult.STARTED);

        assertThat(status(PAST)).isEqualTo(DailyRunStatus.SENT);
        assertThat(trending.calls).hasValue(3);
        assertThat(count("select count(*) from trending_snapshot where period = 'DAILY' and success = false"))
                .isZero();
        assertThat(count("select count(*) from trending_snapshot where period = 'DAILY' and success = true"))
                .isEqualTo(1);
        assertThat(mail.recipients()).containsExactly(OPERATOR);
    }

    @Test
    void 수집을_놓친_날도_실행하면_SENT까지_간다() {
        clock.set(PAST, LocalTime.of(5, 10));
        transitions.createMissed(PAST, clock.instant());
        clock.set(PAST.plusDays(1), LocalTime.of(15, 0));

        assertThat(admin.startDailyBatch(PAST)).isEqualTo(BatchStartResult.STARTED);

        assertThat(status(PAST)).isEqualTo(DailyRunStatus.SENT);
        assertThat(run(PAST).getCollectStartedAt()).isEqualTo(clock.instant());
        assertThat(mail.recipients()).containsExactly(OPERATOR);
    }

    @Test
    void ANALYZING에서_SEND_MISSED가_된_날은_대기_행만_AI를_부르고_preview를_지금_설정으로_다시_고정해_SENT까지_간다() {
        DailyRun before = sendMissedWhileAnalyzing(false);
        Map<Integer, String> fullBefore = hooks(before.getId());

        assertThat(admin.startDailyBatch(PAST)).isEqualTo(BatchStartResult.STARTED);

        DailyRun after = run(PAST);
        assertThat(after.getStatus()).isEqualTo(DailyRunStatus.SENT);
        assertThat(trending.calls).as("수집 다시 안 함").hasValue(0);
        assertThat(github.calls).as("상세 수집 다시 안 함").hasValue(0);
        assertThat(llm.requests).hasSize(5);
        for (int rank = 6; rank <= 10; rank++) {
            assertThat(llm.requestsFor(AdminFakes.Trending.name(rank))).isEqualTo(1);
        }
        Map<Integer, String> fullAfter = hooks(after.getId());
        for (int rank = 1; rank <= 5; rank++) {
            assertThat(fullAfter.get(rank)).as("기존 전체 소개 그대로").isEqualTo(fullBefore.get(rank));
        }
        assertThat(after.getPreview()).as("지금 설정(미리보기 모드 켜짐)으로 다시 고정").isTrue();
        assertThat(mail.recipients()).containsExactly(OPERATOR);
        assertThat(count("select count(*) from introduction where run_id = ? and final_volume = 'FULL'", after.getId()))
                .isEqualTo(10);
    }

    @Test
    void 마감이_켜져_있고_07시50분_이후면_정기_배치는_짧은_소개를_만들고_관리_실행은_전체_소개를_만든다() {
        LocalDate today = PAST.plusDays(1);
        clock.set(today, LocalTime.of(5, 0));
        github.onCall = () -> clock.set(today, LocalTime.of(7, 55)); // 상세 수집 중 07:50이 지남

        runner.tick();

        assertThat(status(today)).isEqualTo(DailyRunStatus.READY);
        assertThat(count(
                        "select count(*) from introduction where run_id = ? and analysis_status = 'DEADLINE_PASSED'",
                        run(today).getId()))
                .isEqualTo(10);
        assertThat(llm.requests).isEmpty();

        github.onCall = () -> {};
        assertThat(admin.startDailyBatch(PAST)).isEqualTo(BatchStartResult.STARTED); // 07:55, 지난 날짜
        assertThat(count(
                        "select count(*) from introduction where run_id = ? and analysis_status = 'DEADLINE_PASSED'",
                        run(PAST).getId()))
                .isZero();
        assertThat(count(
                        "select count(*) from introduction where run_id = ? and analysis_status = 'DONE'",
                        run(PAST).getId()))
                .isEqualTo(10);
    }

    // ── 다시 분석 ────────────────────────────────────────────────────

    @Test
    void SENT_날의_AI_실패_짧은_소개를_다시_분석해_성공하면_전체_소개가_되고_비용은_더해지며_발송_기록은_그대로다() {
        DailyRun run = sentDay();
        Map<String, Object> before = intro(run.getId(), 3);
        assertThat(before.get("short_reason")).isEqualTo("AI_FAILED");
        assertThat(before.get("final_volume")).isEqualTo("SHORT");
        int deliveries = count("select count(*) from delivery");
        llm.byRepo.put(AdminFakes.Trending.name(3), r -> AdminFakes.Llm.ok("새 훅"));

        assertThat(admin.reanalyze(PAST, "OWNER3/Repo3")).isEqualTo(ReanalyzeResult.DONE); // 대소문자 무시

        Map<String, Object> after = intro(run.getId(), 3);
        assertThat(after.get("volume")).isEqualTo("FULL");
        assertThat(after.get("final_volume")).isEqualTo("FULL");
        assertThat(after.get("short_reason")).isNull();
        assertThat(after.get("analysis_status")).isEqualTo("DONE");
        assertThat(after.get("hook")).isEqualTo("새 훅");
        assertThat(after.get("ai_raw_output"))
                .isEqualTo(AdminFakes.Llm.ok("새 훅").text());
        assertThat(after.get("ai_failure_reason")).isNull();
        BigDecimal newCost = cost(
                AdminFakes.Llm.ok("새 훅").inputTokens(), AdminFakes.Llm.ok("새 훅").outputTokens());
        assertThat((BigDecimal) after.get("cost_usd"))
                .isEqualByComparingTo(((BigDecimal) before.get("cost_usd")).add(newCost));

        DailyRun reloaded = run(PAST);
        Optional<RepoCardView> card = digests.build(reloaded).newRepos().stream()
                .filter(c -> c.fullName().equals(AdminFakes.Trending.name(3)))
                .findFirst();
        assertThat(card).get().extracting(RepoCardView::hook).isEqualTo("새 훅");
        assertThat(count("select count(*) from delivery")).isEqualTo(deliveries);
        assertThat(reloaded.getSubject()).isEqualTo(run.getSubject());
        assertThat(reloaded.getPreheader()).isEqualTo(run.getPreheader());
        assertThat(alerts.types).isEmpty();
        assertThat(admin.runningDates()).isEmpty();
    }

    @Test
    void 전체_소개를_다시_분석했는데_refusal이면_글과_분량은_그대로이고_실패_이유와_본문만_바뀌며_비용이_더해진다() {
        DailyRun run = sentDay();
        Map<String, Object> before = intro(run.getId(), 1);
        llm.byRepo.put(AdminFakes.Trending.name(1), r -> AdminFakes.Llm.refusal());

        assertThat(admin.reanalyze(PAST, AdminFakes.Trending.name(1))).isEqualTo(ReanalyzeResult.AI_FAILED);

        Map<String, Object> after = intro(run.getId(), 1);
        assertThat(after.get("hook")).isEqualTo(before.get("hook"));
        assertThat(after.get("one_liner")).isEqualTo(before.get("one_liner"));
        assertThat(after.get("volume")).isEqualTo("FULL");
        assertThat(after.get("final_volume")).isEqualTo("FULL");
        assertThat(after.get("ai_failure_reason")).isEqualTo("claude-opus-5-5 거절(분류 없음) 뒤 claude-opus-4-8: 거절(분류 없음)");
        assertThat(after.get("ai_raw_output")).isEqualTo("거절");
        assertThat((BigDecimal) after.get("cost_usd"))
                .isEqualByComparingTo(((BigDecimal) before.get("cost_usd"))
                        .add(cost(
                                AdminFakes.Llm.refusal().inputTokens(),
                                AdminFakes.Llm.refusal().outputTokens()))
                        .add(fallbackCost(
                                AdminFakes.Llm.refusal().inputTokens(),
                                AdminFakes.Llm.refusal().outputTokens())));
        assertThat(alerts.types).isEmpty();
    }

    @Test
    void 누적_비용이_한도보다_크면_COST_LIMIT이고_호출하지_않으며_한도와_같으면_호출한다() {
        DailyRun run = sentDay();
        BigDecimal limit = properties.llm().dailyCostLimitUsd();
        jdbc.update("update introduction set cost_usd = 0 where run_id = ?", run.getId());
        jdbc.update(
                "update introduction set cost_usd = ? where run_id = ? and rank = 1",
                limit.add(new BigDecimal("0.000001")),
                run.getId());
        llm.reset();

        assertThat(admin.reanalyze(PAST, AdminFakes.Trending.name(2))).isEqualTo(ReanalyzeResult.COST_LIMIT);
        assertThat(llm.requests).isEmpty();

        jdbc.update("update introduction set cost_usd = ? where run_id = ? and rank = 1", limit, run.getId());
        assertThat(admin.reanalyze(PAST, AdminFakes.Trending.name(2))).isEqualTo(ReanalyzeResult.DONE);
        assertThat(llm.requests).hasSize(1);
        assertThat(alerts.types).as("비용 한도 알림도 보내지 않음").isEmpty();
    }

    @Test
    void 상태_상세_수집_잠금_소개_행이_맞지_않으면_다시_분석하지_않고_알림도_없다() {
        DailyRun run = sentDay();
        llm.reset();
        String full = AdminFakes.Trending.name(1);

        for (DailyRunStatus status : List.of(DailyRunStatus.ANALYZING, DailyRunStatus.READY)) {
            jdbc.update("update daily_run set status = ? where id = ?", status.name(), run.getId());
            assertThat(admin.reanalyze(PAST, full)).as(status.name()).isEqualTo(ReanalyzeResult.NOT_ALLOWED_STATUS);
        }
        jdbc.update("update daily_run set status = 'SENT' where id = ?", run.getId());
        assertThat(admin.reanalyze(PAST, AdminFakes.Trending.name(4))).isEqualTo(ReanalyzeResult.NO_DETAIL);
        assertThat(runner.tryLock(PAST, LockOwner.SCHEDULED)).isTrue();
        try {
            assertThat(admin.reanalyze(PAST, full)).isEqualTo(ReanalyzeResult.BATCH_RUNNING);
        } finally {
            runner.unlock(PAST, LockOwner.SCHEDULED);
        }
        assertThat(admin.reanalyze(PAST, "nobody/none")).isEqualTo(ReanalyzeResult.NOT_FOUND);
        assertThat(admin.reanalyze(PAST, AdminFakes.Trending.name(12)))
                .as("탑10 밖: 소개 행 없음")
                .isEqualTo(ReanalyzeResult.NOT_FOUND);
        assertThat(admin.reanalyze(PAST.minusDays(1), full)).isEqualTo(ReanalyzeResult.NOT_FOUND);
        assertThat(llm.requests).isEmpty();
        assertThat(alerts.types).isEmpty();

        jdbc.update("update daily_run set status = 'SEND_MISSED' where id = ?", run.getId());
        assertThat(admin.reanalyze(PAST, full)).as("SEND_MISSED는 다시 분석할 수 있다").isEqualTo(ReanalyzeResult.DONE);
        assertThat(admin.runningDates()).isEmpty();
    }

    // ── 미리보기 다시 보내기 ─────────────────────────────────────────

    @Test
    void 메일_준비가_끝난_날_미리보기를_다시_보내면_운영자에게만_1통이고_delivery_행은_그대로다() {
        sentDay();
        int deliveries = count("select count(*) from delivery");
        mail.reset();

        assertThat(admin.resendPreview(PAST)).isEqualTo(PreviewResendResult.SENT);
        assertThat(mail.recipients()).containsExactly(OPERATOR);
        assertThat(count("select count(*) from delivery")).isEqualTo(deliveries);

        assertThat(admin.resendPreview(PAST)).isEqualTo(PreviewResendResult.SENT);
        assertThat(mail.recipients()).containsExactly(OPERATOR, OPERATOR);
        assertThat(mail.recipients()).doesNotContainAnyElementsOf(SUBSCRIBERS);
    }

    @Test
    void BE_053_다시_분석한_뒤_미리보기를_다시_보내면_바뀐_내용으로_다시_조립한_메일이_간다() {
        sentDay();
        String hook = "다시 분석으로 바뀐 훅";
        mail.reset();
        assertThat(admin.resendPreview(PAST)).isEqualTo(PreviewResendResult.SENT);
        assertThat(mail.sent)
                .singleElement()
                .satisfies(m -> assertThat(m.html()).doesNotContain(hook));
        llm.byRepo.put(AdminFakes.Trending.name(3), r -> AdminFakes.Llm.ok(hook));
        assertThat(admin.reanalyze(PAST, AdminFakes.Trending.name(3))).isEqualTo(ReanalyzeResult.DONE);
        mail.reset();

        assertThat(admin.resendPreview(PAST)).isEqualTo(PreviewResendResult.SENT);

        assertThat(mail.sent).singleElement().satisfies(m -> {
            assertThat(m.to()).isEqualTo(OPERATOR);
            assertThat(m.html()).contains(hook);
            assertThat(m.text()).contains(hook);
        });
    }

    @Test
    void 메일_준비_전이면_NOT_PREPARED_행이_없으면_NOT_FOUND이고_메일이_가지_않는다() {
        LocalDate missed = PAST.minusDays(1);
        transitions.createMissed(missed, clock.instant());

        assertThat(admin.resendPreview(missed)).isEqualTo(PreviewResendResult.NOT_PREPARED);
        assertThat(admin.resendPreview(PAST)).isEqualTo(PreviewResendResult.NOT_FOUND);
        assertThat(mail.sent).isEmpty();
    }

    @Test
    void 메일_발송이_예외를_던지면_FAILED이고_로그에_주소가_없다() {
        sentDay();
        mail.failure = new IllegalStateException("수신 거부: " + OPERATOR);
        Logger logger = (Logger) LoggerFactory.getLogger(AdminBatchService.class);
        ListAppender<ILoggingEvent> logs = new ListAppender<>();
        logs.start();
        logger.addAppender(logs);
        try {
            assertThat(admin.resendPreview(PAST)).isEqualTo(PreviewResendResult.FAILED);
        } finally {
            logger.detachAppender(logs);
        }
        assertThat(logs.list).isNotEmpty().allSatisfy(e -> {
            assertThat(e.getFormattedMessage()).doesNotContain("@");
            assertThat(e.getThrowableProxy()).isNull();
        });
    }

    // ── AI 입력 ──────────────────────────────────────────────────────

    @Test
    void 상세_수집이_성공한_레포의_AI_입력은_AI_분석_단계가_보낸_것과_같고_실패한_레포는_빈_값이다() {
        sentDay();
        String sent = llm.lastFor(AdminFakes.Trending.name(1)).userPrompt();

        Optional<AdminPrompt> input = admin.analysisInput(PAST, "Owner1/REPO1");

        assertThat(input).isPresent();
        assertThat(input.get().systemPrompt()).isEqualTo(AnalysisPrompt.SYSTEM_PROMPT);
        assertThat(input.get().userPrompt()).isEqualTo(sent);
        assertThat(admin.analysisInput(PAST, AdminFakes.Trending.name(4))).isEmpty();
        assertThat(admin.analysisInput(PAST, "nobody/none")).isEmpty();
        assertThat(admin.analysisInput(PAST.minusDays(1), AdminFakes.Trending.name(1)))
                .isEmpty();
    }

    private BigDecimal fallbackCost(long inputTokens, long outputTokens) {
        GitjoopProperties.Llm llmProps = properties.llm();
        return llmProps.fallbackInputPricePerMtok()
                .multiply(BigDecimal.valueOf(inputTokens))
                .add(llmProps.fallbackOutputPricePerMtok().multiply(BigDecimal.valueOf(outputTokens)))
                .divide(BigDecimal.valueOf(1_000_000), 6, RoundingMode.HALF_UP);
    }

    private BigDecimal cost(long inputTokens, long outputTokens) {
        GitjoopProperties.Llm llmProps = properties.llm();
        return llmProps.inputPricePerMtok()
                .multiply(BigDecimal.valueOf(inputTokens))
                .add(llmProps.outputPricePerMtok().multiply(BigDecimal.valueOf(outputTokens)))
                .divide(BigDecimal.valueOf(1_000_000), 6, RoundingMode.HALF_UP);
    }
}
