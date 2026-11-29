package com.gitjoop.batch.schedule;

import static com.gitjoop.core.run.DailyRunStatus.ANALYZING;
import static com.gitjoop.core.run.DailyRunStatus.COLLECTING;
import static com.gitjoop.core.run.DailyRunStatus.COLLECT_FAILED;
import static com.gitjoop.core.run.DailyRunStatus.FETCHING_DETAIL;
import static com.gitjoop.core.run.DailyRunStatus.READY;
import static com.gitjoop.core.run.DailyRunStatus.SELECTING;
import static com.gitjoop.core.run.DailyRunStatus.SENDING;
import static com.gitjoop.core.run.DailyRunStatus.SENT;
import static com.gitjoop.core.run.DailyRunStatus.SEND_MISSED;

import com.gitjoop.batch.analyze.AnalyzeStep;
import com.gitjoop.batch.collect.CollectStep;
import com.gitjoop.batch.detail.DetailStep;
import com.gitjoop.batch.select.SelectStep;
import com.gitjoop.batch.send.PrepareStep;
import com.gitjoop.batch.send.SendStep;
import com.gitjoop.core.config.CoreConfiguration;
import com.gitjoop.core.config.GitjoopProperties;
import com.gitjoop.core.port.OperatorAlertPort;
import com.gitjoop.core.run.DailyRun;
import com.gitjoop.core.run.DailyRunStatus;
import com.gitjoop.core.view.AlertType;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.EnumSet;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CancellationException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * 하루 배치의 순서와 상태 전이 (02-architecture.md §2.2·§2.3, BE-012). 단계는 결과만 돌려주고, 상태를 바꾸고 운영자 알림을
 * 보내는 것은 이 클래스뿐이다({@link DailyRunTransitions}로 바꿈).
 *
 * <p>상태는 <b>지금 실행 중이거나 다음에 실행할 단계</b>다. 단계가 끝나면 상태를 다음 단계 이름으로 바꿔 커밋하고 다음 단계를 부른다.
 * 그래서 몇 번을 불러도(tick 반복, 재시작) 같은 상태의 단계를 다시 부를 뿐이고 단계는 멱등이다.
 *
 * <ul>
 *   <li>{@link #checkClock()}: 시각 규칙. 05:00~05:04에 오늘 행이 없으면 {@code COLLECTING}으로 만들고, 05:05 이후에도
 *       없으면 {@code MISSED} + {@code COLLECT_MISSED} 알림. 08:05 이후에 {@code COLLECTING}~{@code READY}이면
 *       {@code SEND_MISSED} + 알림.</li>
 *   <li>{@link #advanceToday()}: 오늘 행의 상태에 맞는 단계를 차례로 부른다. {@code READY}는 08:00~08:04에만 발송으로 넘어간다.</li>
 *   <li>{@link #recoverInterruptedSend()}: 앱 시작 때 오늘 행이 {@code SENDING}이면 발송 단계를 다시 부르지 않고
 *       {@code SENT} + {@code send_interrupted = true} + {@code SEND_INTERRUPTED} 알림.</li>
 *   <li>{@link #runDay(LocalDate)}: 시각 규칙 없이 그 날짜의 배치를 끝까지 돈다(local 관리용 명령).</li>
 * </ul>
 *
 * 알림은 상태를 끝 상태로 바꾼 쪽만(조건부 전이에 성공한 쪽만) 보내므로 하루 1통이다. 보내기에 실패해도 다시 보내지 않는다(로그만).
 *
 * <p>단계가 {@link CancellationException}을 던지면(앱 종료 등 인터럽트) 상태를 바꾸지 않고 알림도 보내지 않는다. 그 밖의 예외는
 * 수집 단계면 수집 실패로 보고(재시도 없음, F-016), 다른 단계면 상태를 그대로 두고 로그만 남겨 다음 tick에서 같은 단계를 다시
 * 부른다. 발송 단계가 예외로 끝나면 발송 도중 중단과 같이 처리한다.
 */
@Component
public class DailyBatchRunner {

    private static final Logger log = LoggerFactory.getLogger(DailyBatchRunner.class);

    /** 05:00 수집, 08:00 발송 시작의 허용 시간 (DEC-11). 05:04·08:04까지 시작하면 정상. */
    static final Duration START_GRACE = Duration.ofMinutes(5);

    /** 08:05에 이 상태면 {@code SEND_MISSED} (§2.3). */
    static final Set<DailyRunStatus> NOT_YET_SENDING = EnumSet.of(COLLECTING, SELECTING, FETCHING_DETAIL, ANALYZING, READY);

    private final CollectStep collectStep;
    private final SelectStep selectStep;
    private final DetailStep detailStep;
    private final AnalyzeStep analyzeStep;
    private final PrepareStep prepareStep;
    private final SendStep sendStep;
    private final DailyRunTransitions transitions;
    private final OperatorAlertPort alerts;
    private final Clock clock;
    private final LocalTime collectAt;
    private final LocalTime sendAt;

    public DailyBatchRunner(CollectStep collectStep, SelectStep selectStep, DetailStep detailStep, AnalyzeStep analyzeStep,
            PrepareStep prepareStep, SendStep sendStep, DailyRunTransitions transitions, OperatorAlertPort alerts,
            Clock clock, GitjoopProperties properties) {
        this.collectStep = collectStep;
        this.selectStep = selectStep;
        this.detailStep = detailStep;
        this.analyzeStep = analyzeStep;
        this.prepareStep = prepareStep;
        this.sendStep = sendStep;
        this.transitions = transitions;
        this.alerts = alerts;
        this.clock = clock;
        this.collectAt = properties.schedule().collectAt();
        this.sendAt = properties.schedule().sendAt();
    }

    /** 시각 규칙을 보고 오늘 배치를 할 수 있는 데까지 진행한다. 몇 번 불러도 각 단계는 하루 1번만 끝까지 돈다. */
    public void tick() {
        checkClock();
        advanceToday();
    }

    // ── 시각 규칙 ────────────────────────────────────────────────────

    /** 오늘 행 만들기({@code COLLECTING}/{@code MISSED})와 08:05 {@code SEND_MISSED}. 단계는 부르지 않는다. */
    public void checkClock() {
        Instant now = clock.instant();
        LocalDateTime local = LocalDateTime.ofInstant(now, CoreConfiguration.ZONE);
        LocalDate today = local.toLocalDate();
        Optional<DailyRun> run = transitions.find(today);
        if (run.isEmpty()) {
            LocalDateTime collectStart = today.atTime(collectAt);
            if (local.isBefore(collectStart)) {
                return;
            }
            if (local.isBefore(collectStart.plus(START_GRACE))) {
                transitions.createCollecting(today, now);
                log.info("하루 배치 시작: {}", today);
            } else if (transitions.createMissed(today, now)) {
                log.warn("수집 놓침: {} {}까지 수집을 시작하지 못함", today, collectStart.plus(START_GRACE).toLocalTime());
                alert(AlertType.COLLECT_MISSED, today, collectAt.plus(START_GRACE)
                        + "까지 Trending 수집을 시작하지 못했습니다. 그날은 분석·발송을 하지 않습니다.");
            }
            return;
        }
        if (sendWindowClosed(today, local)) {
            markSendMissed(run.get().getId(), today, now);
        }
    }

    private boolean sendWindowClosed(LocalDate runDate, LocalDateTime now) {
        return !now.isBefore(runDate.atTime(sendAt).plus(START_GRACE));
    }

    private boolean markSendMissed(long runId, LocalDate runDate, Instant now) {
        DailyRunStatus before = transitions.transition(runId, NOT_YET_SENDING, SEND_MISSED, now);
        if (before == null) {
            return false;
        }
        log.warn("발송 놓침: {} {}까지 발송을 시작하지 못함 (그때 상태 {})", runDate, sendAt.plus(START_GRACE), before);
        alert(AlertType.SEND_MISSED, runDate, sendAt.plus(START_GRACE)
                + "까지 발송을 시작하지 못했습니다(그때 상태 " + before + "). 그날 메일은 보내지 않습니다.");
        return true;
    }

    // ── 앱 시작 ──────────────────────────────────────────────────────

    /** 앱 시작 때 한 번 부른다. 오늘 행이 {@code SENDING}이면 발송 도중 중단으로 끝낸다(§2.2). */
    public void recoverInterruptedSend() {
        Instant now = clock.instant();
        LocalDate today = LocalDate.ofInstant(now, CoreConfiguration.ZONE);
        transitions.find(today)
                .filter(run -> run.getStatus() == SENDING)
                .ifPresent(run -> finishInterrupted(run, now, "앱이 다시 시작될 때 발송 중이었습니다."));
    }

    private void finishInterrupted(DailyRun run, Instant now, String why) {
        if (transitions.finishInterrupted(run.getId(), now)) {
            log.warn("발송 중단: {} {}", run.getRunDate(), why);
            alert(AlertType.SEND_INTERRUPTED, run.getRunDate(),
                    why + " 남은 구독자에게는 그날 보내지 않습니다.");
        }
    }

    // ── 단계 진행 ────────────────────────────────────────────────────

    /** 오늘 행이 있으면 상태에 맞는 단계를 차례로 부른다. 시각 규칙(08:00~08:04 발송, 08:05 놓침)을 지킨다. */
    public void advanceToday() {
        LocalDate today = LocalDate.ofInstant(clock.instant(), CoreConfiguration.ZONE);
        transitions.find(today).ifPresent(run -> advance(run.getId(), true));
    }

    /**
     * local 관리용 명령: 시각 규칙 없이 그 날짜의 배치를 끝까지 돈다. 행이 없으면 {@code COLLECTING}으로 만든다.
     * 이미 끝 상태인 날은 아무것도 하지 않는다.
     *
     * @return 마친 뒤 상태
     */
    public DailyRunStatus runDay(LocalDate runDate) {
        DailyRun run = transitions.createCollecting(runDate, clock.instant());
        advance(run.getId(), false);
        return transitions.findById(run.getId()).map(DailyRun::getStatus).orElseThrow();
    }

    /**
     * @param timed {@code true}면 시각 규칙을 지킨다. {@code false}면 시각과 상관없이 끝까지 간다(관리용 명령).
     */
    private void advance(long runId, boolean timed) {
        while (!Thread.currentThread().isInterrupted()) {
            DailyRun run = transitions.findById(runId).orElse(null);
            if (run == null) {
                return;
            }
            DailyRunStatus status = run.getStatus();
            if (timed && NOT_YET_SENDING.contains(status)
                    && sendWindowClosed(run.getRunDate(), LocalDateTime.now(clock.withZone(CoreConfiguration.ZONE)))) {
                markSendMissed(runId, run.getRunDate(), clock.instant());
                return;
            }
            try {
                if (!step(run, status, timed)) {
                    return;
                }
            } catch (CancellationException e) {
                log.info("{} {} 단계 중단(인터럽트). 상태를 그대로 두고 다음에 같은 단계부터 다시 한다", run.getRunDate(), status);
                return;
            } catch (RuntimeException e) {
                log.error("{} {} 단계 실패. 상태를 그대로 두고 다음 tick에서 다시 부른다", run.getRunDate(), status, e);
                return;
            }
        }
    }

    /** 상태에 맞는 단계를 부르고 다음 상태로 바꾼다. 다음 단계로 계속 가면 {@code true}. */
    private boolean step(DailyRun run, DailyRunStatus status, boolean timed) {
        long id = run.getId();
        return switch (status) {
            case COLLECTING -> collect(run);
            case SELECTING -> {
                selectStep.run(id); // 결과는 SELECTED 하나뿐이라 보지 않는다 (gitjoop-docs#46)
                yield transitions.transition(id, SELECTING, FETCHING_DETAIL, clock.instant());
            }
            case FETCHING_DETAIL -> {
                detailStep.run(id);
                yield transitions.transition(id, FETCHING_DETAIL, ANALYZING, clock.instant());
            }
            case ANALYZING -> {
                analyzeStep.run(id); // 07:50 이후에는 남은 레포를 짧은 소개로 바꾸고 끝남 (BE-005)
                prepareStep.run(id);
                yield transitions.transition(id, ANALYZING, READY, clock.instant());
            }
            case READY -> send(run, timed);
            default -> false; // SENDING(앱 시작 때만 처리)과 끝 상태
        };
    }

    private boolean collect(DailyRun run) {
        CollectStep.Result result;
        try {
            result = collectStep.run(run.getId());
        } catch (CancellationException e) {
            throw e;
        } catch (RuntimeException e) {
            log.error("{} 수집 단계 예외. 재시도하지 않고 수집 실패로 처리", run.getRunDate(), e);
            result = CollectStep.Result.FAILED;
        }
        Instant now = clock.instant();
        if (result == CollectStep.Result.SUCCESS) {
            return transitions.transition(run.getId(), COLLECTING, SELECTING, now);
        }
        if (transitions.transition(run.getId(), COLLECTING, COLLECT_FAILED, now)) {
            alert(AlertType.COLLECT_FAILED, run.getRunDate(),
                    "Trending 수집에 실패했습니다. 그날은 분석·발송을 하지 않습니다.");
        }
        return false;
    }

    private boolean send(DailyRun run, boolean timed) {
        Instant now = clock.instant();
        if (timed && LocalDateTime.ofInstant(now, CoreConfiguration.ZONE).isBefore(run.getRunDate().atTime(sendAt))) {
            return false; // 08:00 전. 다음 tick에서 다시 본다
        }
        if (!transitions.transition(run.getId(), READY, SENDING, now)) {
            return false;
        }
        try {
            sendStep.run(run.getId()); // 결과 값은 보지 않는다 (gitjoop-docs#51)
        } catch (CancellationException e) {
            throw e; // SENDING 그대로. 다시 시작하면 발송 도중 중단으로 끝낸다
        } catch (RuntimeException e) {
            log.error("{} 발송 단계 예외. 발송 도중 중단으로 끝낸다", run.getRunDate(), e);
            finishInterrupted(run, clock.instant(), "발송 단계가 오류로 멈췄습니다.");
            return false;
        }
        transitions.transition(run.getId(), SENDING, SENT, clock.instant());
        return false;
    }

    private void alert(AlertType type, LocalDate runDate, String message) {
        try {
            alerts.sendAlert(type, runDate, message);
        } catch (RuntimeException e) {
            log.error("운영자 알림 {}을 보내지 못함 ({}). 다시 보내지 않는다", type, runDate, e);
        }
    }
}
