package com.gitjoop.batch.schedule;

import static com.gitjoop.core.run.DailyRunStatus.ANALYZING;
import static com.gitjoop.core.run.DailyRunStatus.COLLECTING;
import static com.gitjoop.core.run.DailyRunStatus.COLLECT_FAILED;
import static com.gitjoop.core.run.DailyRunStatus.FETCHING_DETAIL;
import static com.gitjoop.core.run.DailyRunStatus.READY;
import static com.gitjoop.core.run.DailyRunStatus.SELECTING;
import static com.gitjoop.core.run.DailyRunStatus.SENDING;
import static com.gitjoop.core.run.DailyRunStatus.SEND_MISSED;
import static com.gitjoop.core.run.DailyRunStatus.SENT;

import com.gitjoop.batch.analyze.AnalyzeStep;
import com.gitjoop.batch.collect.CollectStep;
import com.gitjoop.batch.detail.DetailStep;
import com.gitjoop.batch.select.SelectStep;
import com.gitjoop.batch.send.PrepareStep;
import com.gitjoop.batch.send.SendStep;
import com.gitjoop.core.config.CoreConfiguration;
import com.gitjoop.core.config.GitjoopProperties;
import com.gitjoop.core.log.LogSafe;
import com.gitjoop.core.port.OperatorAlertPort;
import com.gitjoop.core.run.DailyRun;
import com.gitjoop.core.run.DailyRunStatus;
import com.gitjoop.core.run.RunAlertRepository;
import com.gitjoop.core.view.AlertType;
import com.gitjoop.core.view.CardKind;
import com.gitjoop.core.view.DigestView;
import com.gitjoop.core.view.RepoCardView;
import com.gitjoop.core.view.digest.DigestService;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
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
 *   <li>{@link #recoverInterruptedSend()}: 앱 시작 때 {@code SENDING}인 행이 있으면(날짜와 상관없이) 발송 단계를 다시 부르지 않고
 *       {@code SENT} + {@code send_interrupted = true} + {@code SEND_INTERRUPTED} 알림.</li>
 *   <li>{@link #runDay(LocalDate)}: 시각 규칙 없이 그 날짜의 배치를 끝까지 돈다(local 관리용 명령, 관리 페이지 배치 실행).
 *       07:50 마감을 보지 않는다(F-037, 01-backend-setup.md §5.1).</li>
 * </ul>
 *
 * <p><b>날짜 잠금</b> (02-architecture.md §2.1·§6.5, F-037). 같은 날짜의 단계는 앱 안에서 한 번에 하나만 돈다. 정기 배치
 * ({@link #advanceToday()}), 관리용 명령·관리 배치 실행({@link #runDay}), 다시 분석은 그 날짜를 먼저 잡아야
 * ({@link #tryLock}) 단계를 부르고 끝나면 놓는다({@link #unlock}). 잠금은 잡은 쪽({@link LockOwner})을 함께 기억한다.
 * 시각 규칙의 행 만들기는 잠금을 보지 않는다(조건부 전이로 겹침을 막음). 08:05 {@code SEND_MISSED}는 오늘 날짜를
 * {@link LockOwner#ADMIN_BATCH}가 잡고 있을 때만 건너뛴다(정기 배치가 잡고 있으면 그대로 바꿈). 잠금은 메모리에만 있다
 * (두 앱 사이의 잠금은 OPEN-14).
 *
 * 끝 상태 알림은 상태를 끝 상태로 바꾼 쪽만(조건부 전이에 성공한 쪽만) 보내므로 하루 1통이다. 새 알림 2종({@code ALL_SHORT},
 * {@code STEP_FAILED}, DEC-26)은 {@code run_alert}에 먼저 기록·커밋하고 넣었을 때만 보낸다. 보내기에 실패해도 다시 보내지 않는다(로그만).
 *
 * <p>단계가 {@link CancellationException}을 던지면(앱 종료 등 인터럽트) 상태를 바꾸지 않고 알림도 보내지 않는다. 그 밖의 예외는
 * 수집 단계면 수집 실패로 보고(재시도 없음, F-016), 다른 단계면 상태를 그대로 두고 다음 tick에서 같은 단계를 다시 부른다.
 * 선별·상세 수집·AI 분석(메일 준비 포함) 단계는 그날 그 단계의 첫 실패 때 {@code STEP_FAILED} 알림 1통을 보낸다. 같은 run·같은
 * 상태의 연속 실패 로그는 첫 번째만 스택과 함께 error, 이후는 스택 없이 횟수만 warn 한 줄이다(횟수는 메모리, BE-031).
 * 발송 단계가 예외로 끝나면 발송 도중 중단과 같이 처리한다.
 *
 * <p>{@code ANALYZING → READY}로 바꾼 뒤 그날 소개가 1개 이상이고 전체 소개가 0개면 {@code ALL_SHORT} 알림 1통(발송은 막지 않음).
 */
@Component
public class DailyBatchRunner {

    private static final Logger log = LoggerFactory.getLogger(DailyBatchRunner.class);

    /** 05:00 수집, 08:00 발송 시작의 허용 시간 (DEC-11). 05:04·08:04까지 시작하면 정상. */
    static final Duration START_GRACE = Duration.ofMinutes(5);

    /** 08:05에 이 상태면 {@code SEND_MISSED} (§2.3). */
    static final Set<DailyRunStatus> NOT_YET_SENDING =
            EnumSet.of(COLLECTING, SELECTING, FETCHING_DETAIL, ANALYZING, READY);

    /** 예외로 끝나면 그날 첫 실패 때 {@code STEP_FAILED} 알림을 보내는 상태 (02-architecture.md §2.3·§2.4, DEC-26 ②). */
    static final Set<DailyRunStatus> STEP_FAILED_ALERT = EnumSet.of(SELECTING, FETCHING_DETAIL, ANALYZING);

    static final String ALL_SHORT_KEY = "ALL_SHORT";
    static final String STEP_FAILED_KEY_PREFIX = "STEP_FAILED:";

    private final CollectStep collectStep;
    private final SelectStep selectStep;
    private final DetailStep detailStep;
    private final AnalyzeStep analyzeStep;
    private final PrepareStep prepareStep;
    private final SendStep sendStep;
    private final DailyRunTransitions transitions;
    private final OperatorAlertPort alerts;
    private final RunAlertRepository runAlerts;
    private final DigestService digests;
    private final Clock clock;
    private final LocalTime collectAt;
    private final LocalTime sendAt;

    /** 날짜 잠금을 잡은 쪽 (02-architecture.md §6.5). */
    public enum LockOwner {
        /** 정기 배치(tick의 작업 스레드, {@link #advanceToday()}). */
        SCHEDULED,
        /** 관리용 명령·관리 페이지 배치 실행({@link #runDay}). */
        ADMIN_BATCH,
        /** 관리 페이지 다시 분석. */
        REANALYZE
    }

    /** 지금 단계를 돌리는 날짜와 잡은 쪽. {@code locks}로 지킨다(08:05 판단과 잠금 잡기가 엇갈리지 않게). */
    private final Map<LocalDate, LockOwner> locks = new HashMap<>();

    /** 같은 run·같은 상태의 연속 실패 횟수 (로그 요약용). 메모리에만 두므로 앱을 다시 시작하면 처음부터 센다. */
    private FailureStreak streak;

    private record FailureStreak(long runId, DailyRunStatus status, int count) {}

    public DailyBatchRunner(
            CollectStep collectStep,
            SelectStep selectStep,
            DetailStep detailStep,
            AnalyzeStep analyzeStep,
            PrepareStep prepareStep,
            SendStep sendStep,
            DailyRunTransitions transitions,
            OperatorAlertPort alerts,
            RunAlertRepository runAlerts,
            DigestService digests,
            Clock clock,
            GitjoopProperties properties) {
        this.collectStep = collectStep;
        this.selectStep = selectStep;
        this.detailStep = detailStep;
        this.analyzeStep = analyzeStep;
        this.prepareStep = prepareStep;
        this.sendStep = sendStep;
        this.transitions = transitions;
        this.alerts = alerts;
        this.runAlerts = runAlerts;
        this.digests = digests;
        this.clock = clock;
        this.collectAt = properties.schedule().collectAt();
        this.sendAt = properties.schedule().sendAt();
    }

    // ── 날짜 잠금 ────────────────────────────────────────────────────

    /**
     * 그 날짜를 잡는다. 이미 누가 잡고 있으면 잡지 않는다.
     *
     * @return 잡았으면 {@code true}
     */
    public boolean tryLock(LocalDate runDate, LockOwner owner) {
        synchronized (locks) {
            return locks.putIfAbsent(runDate, owner) == null;
        }
    }

    /** 그 날짜를 {@code owner}가 잡고 있으면 놓는다. 다른 쪽이 잡고 있으면 아무것도 하지 않는다. */
    public void unlock(LocalDate runDate, LockOwner owner) {
        synchronized (locks) {
            locks.remove(runDate, owner);
        }
    }

    /** 지금 단계를 돌리는 날짜(잡은 쪽과 상관없이). 없으면 빈 집합. 돌려준 집합은 고칠 수 없는 복사본이다. */
    public Set<LocalDate> runningDates() {
        synchronized (locks) {
            return Set.copyOf(locks.keySet());
        }
    }

    /** 그 날짜를 잡은 쪽. 잡은 쪽이 없으면 {@code null}. */
    LockOwner lockOwner(LocalDate runDate) {
        synchronized (locks) {
            return locks.get(runDate);
        }
    }

    /** 시각 규칙을 보고 오늘 배치를 할 수 있는 데까지 진행한다. 몇 번 불러도 각 단계는 하루 1번만 끝까지 돈다. */
    public void tick() {
        checkClock();
        advanceToday();
    }

    // ── 시각 규칙 ────────────────────────────────────────────────────

    /**
     * 오늘 행 만들기({@code COLLECTING}/{@code MISSED})와 08:05 {@code SEND_MISSED}. 단계는 부르지 않는다. 행 만들기는 날짜
     * 잠금을 보지 않고, 08:05 처리는 오늘 날짜를 관리 배치 실행({@link LockOwner#ADMIN_BATCH})이 잡고 있으면 하지 않는다.
     */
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
                log.warn(
                        "수집 놓침: {} {}까지 수집을 시작하지 못함",
                        today,
                        collectStart.plus(START_GRACE).toLocalTime());
                alert(
                        AlertType.COLLECT_MISSED,
                        today,
                        collectAt.plus(START_GRACE) + "까지 Trending 수집을 시작하지 못했습니다. 그날은 분석·발송을 하지 않습니다.");
            }
            return;
        }
        if (sendWindowClosed(today, local)) {
            // 판단과 전이는 잠금을 쥔 채 한다: 관리 배치 실행이 날짜를 잡고 끝난 날을 다시 연 뒤에 SEND_MISSED로 덮지 않게.
            // 알림(외부 호출)은 잠금 밖에서 보낸다.
            DailyRunStatus before;
            synchronized (locks) {
                if (locks.get(today) == LockOwner.ADMIN_BATCH) {
                    return; // 관리 페이지가 오늘을 다시 돌리는 중 (§2.3 08:05)
                }
                before = transitions.transition(run.get().getId(), NOT_YET_SENDING, SEND_MISSED, now);
            }
            if (before != null) {
                sendMissed(today, before);
            }
        }
    }

    private boolean sendWindowClosed(LocalDate runDate, LocalDateTime now) {
        return !now.isBefore(runDate.atTime(sendAt).plus(START_GRACE));
    }

    private void markSendMissed(long runId, LocalDate runDate, Instant now) {
        DailyRunStatus before = transitions.transition(runId, NOT_YET_SENDING, SEND_MISSED, now);
        if (before != null) {
            sendMissed(runDate, before);
        }
    }

    private void sendMissed(LocalDate runDate, DailyRunStatus before) {
        log.warn("발송 놓침: {} {}까지 발송을 시작하지 못함 (그때 상태 {})", runDate, sendAt.plus(START_GRACE), before);
        alert(
                AlertType.SEND_MISSED,
                runDate,
                sendAt.plus(START_GRACE) + "까지 발송을 시작하지 못했습니다(그때 상태 " + before + "). 그날 메일은 보내지 않습니다.");
    }

    // ── 앱 시작 ──────────────────────────────────────────────────────

    /**
     * 앱 시작 때 한 번 부른다. {@code SENDING}인 행은 날짜와 상관없이(어제 발송 중에 멈추고 다음 날 시작해도) 발송 도중 중단으로
     * 끝낸다(§2.2, gitjoop-docs#60).
     */
    public void recoverInterruptedSend() {
        Instant now = clock.instant();
        for (DailyRun run : transitions.findAllByStatus(SENDING)) {
            finishInterrupted(run, now, "앱이 다시 시작될 때 발송 중이었습니다.");
        }
    }

    private void finishInterrupted(DailyRun run, Instant now, String why) {
        if (transitions.finishInterrupted(run.getId(), now)) {
            log.warn("발송 중단: {} {}", run.getRunDate(), why);
            alert(AlertType.SEND_INTERRUPTED, run.getRunDate(), why + " 남은 구독자에게는 그날 보내지 않습니다.");
        }
    }

    // ── 단계 진행 ────────────────────────────────────────────────────

    /**
     * 오늘 행이 있으면 상태에 맞는 단계를 차례로 부른다. 시각 규칙(08:00~08:04 발송, 08:05 놓침, 07:50 마감)을 지킨다.
     * 오늘 날짜를 잡지 못하면(관리 실행·다시 분석이 도는 중) 단계를 부르지 않는다.
     */
    public void advanceToday() {
        LocalDate today = LocalDate.ofInstant(clock.instant(), CoreConfiguration.ZONE);
        Optional<DailyRun> run = transitions.find(today);
        if (run.isEmpty()) {
            return;
        }
        if (!tryLock(today, LockOwner.SCHEDULED)) {
            log.debug("{} 날짜를 다른 실행({})이 잡고 있어 정기 배치 단계를 부르지 않는다", today, lockOwner(today));
            return;
        }
        try {
            advance(run.get().getId(), true);
        } finally {
            unlock(today, LockOwner.SCHEDULED);
        }
    }

    /**
     * 관리용 명령: 시각 규칙 없이 그 날짜의 배치를 끝까지 돈다. 행이 없으면 {@code COLLECTING}으로 만든다. 이미 끝 상태인 날은
     * 아무것도 하지 않는다. 07:50 마감을 보지 않는다. 그 날짜를 {@link LockOwner#ADMIN_BATCH}로 잡고 돌고 끝나면 놓는다. 잡지
     * 못하면(정기 배치·다른 실행이 도는 중) 단계를 부르지 않고 지금 상태를 돌려준다.
     *
     * @return 마친 뒤 상태. 날짜를 잡지 못했고 그날 행도 없으면 {@code null}
     */
    public DailyRunStatus runDay(LocalDate runDate) {
        if (!tryLock(runDate, LockOwner.ADMIN_BATCH)) {
            log.warn("{} 날짜를 다른 실행({})이 잡고 있어 단계를 부르지 않는다", runDate, lockOwner(runDate));
            return transitions.find(runDate).map(DailyRun::getStatus).orElse(null);
        }
        try {
            return runDayLocked(runDate);
        } finally {
            unlock(runDate, LockOwner.ADMIN_BATCH);
        }
    }

    /**
     * {@link #runDay}와 같고, 날짜는 부르는 쪽이 이미 {@link LockOwner#ADMIN_BATCH}로 잡고 있다(관리 페이지 배치 실행이
     * 요청 스레드에서 잡고 실행 스레드에서 부름). 잠금은 놓지 않는다(잡은 쪽이 놓음).
     *
     * @throws IllegalStateException 그 날짜를 {@link LockOwner#ADMIN_BATCH}가 잡고 있지 않을 때
     */
    public DailyRunStatus runDayLocked(LocalDate runDate) {
        if (lockOwner(runDate) != LockOwner.ADMIN_BATCH) {
            throw new IllegalStateException("관리 배치 실행이 날짜를 잡고 있지 않다: " + runDate);
        }
        DailyRun run = transitions.createCollecting(runDate, clock.instant());
        advance(run.getId(), false);
        return transitions.findById(run.getId()).map(DailyRun::getStatus).orElseThrow();
    }

    /**
     * @param timed {@code true}면 시각 규칙(07:50 마감 포함)을 지킨다. {@code false}면 시각과 상관없이 끝까지 간다(관리용 명령).
     */
    private void advance(long runId, boolean timed) {
        while (!Thread.currentThread().isInterrupted()) {
            DailyRun run = transitions.findById(runId).orElse(null);
            if (run == null) {
                return;
            }
            DailyRunStatus status = run.getStatus();
            if (timed
                    && NOT_YET_SENDING.contains(status)
                    && sendWindowClosed(
                            run.getRunDate(), LocalDateTime.ofInstant(clock.instant(), CoreConfiguration.ZONE))) {
                markSendMissed(runId, run.getRunDate(), clock.instant());
                return;
            }
            boolean next;
            try {
                next = step(run, status, timed);
            } catch (CancellationException e) {
                log.info("{} {} 단계 중단(인터럽트). 상태를 그대로 두고 다음에 같은 단계부터 다시 한다", run.getRunDate(), status);
                return;
            } catch (RuntimeException e) {
                stepFailed(run, status, e);
                return;
            }
            clearStreak(runId, status);
            if (!next) {
                return;
            }
        }
    }

    /** 단계 예외: 로그(연속 실패는 요약)와 그날 그 단계의 첫 실패 알림. 상태는 그대로 두고 다음 tick에서 다시 부른다. */
    private void stepFailed(DailyRun run, DailyRunStatus status, RuntimeException e) {
        int count = countFailure(run.getId(), status);
        String causes = LogSafe.describe(e);
        if (count == 1) {
            log.error("{} {} 단계 실패. 상태를 그대로 두고 다음 tick에서 다시 부른다", run.getRunDate(), status, e);
        } else {
            log.warn("{} {} 단계 실패 {}번째 ({})", run.getRunDate(), status, count, causes);
        }
        if (STEP_FAILED_ALERT.contains(status)) {
            alertOnce(
                    run,
                    STEP_FAILED_KEY_PREFIX + status,
                    AlertType.STEP_FAILED,
                    status + " 단계가 실패했습니다 ("
                            + causes + "). 상태를 그대로 두고 다음 tick에서 다시 시도합니다. " + sendAt.plus(START_GRACE)
                            + "까지 발송을 시작하지 못하면 발송 놓침 알림이 갑니다.");
        }
    }

    private synchronized int countFailure(long runId, DailyRunStatus status) {
        FailureStreak s = streak;
        int count = s != null && s.runId() == runId && s.status() == status ? s.count() + 1 : 1;
        streak = new FailureStreak(runId, status, count);
        return count;
    }

    /** 그 상태의 단계가 예외 없이 끝나면 연속 실패 횟수를 지운다. */
    private synchronized void clearStreak(long runId, DailyRunStatus status) {
        FailureStreak s = streak;
        if (s != null && s.runId() == runId && s.status() == status) {
            streak = null;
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
                analyzeStep.run(id, timed); // 정기 배치만 07:50 마감을 본다 (BE-005, F-037)
                prepareStep.run(id);
                boolean ready = transitions.transition(id, ANALYZING, READY, clock.instant());
                if (ready) {
                    checkAllShort(run);
                }
                yield ready;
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
            alert(AlertType.COLLECT_FAILED, run.getRunDate(), "Trending 수집에 실패했습니다. 그날은 분석·발송을 하지 않습니다.");
        }
        return false;
    }

    private boolean send(DailyRun run, boolean timed) {
        Instant now = clock.instant();
        if (timed
                && LocalDateTime.ofInstant(now, CoreConfiguration.ZONE)
                        .isBefore(run.getRunDate().atTime(sendAt))) {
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

    /**
     * {@code READY}가 된 날: 소개가 1개 이상이고 전체 소개({@code FULL})가 0개면 {@code ALL_SHORT} 알림 1통 (DEC-26 ①).
     * 확인이 실패해도 발송 흐름은 막지 않는다(로그만).
     */
    private void checkAllShort(DailyRun run) {
        try {
            DailyRun ready = transitions.findById(run.getId()).orElse(run);
            DigestView digest = digests.build(ready);
            List<RepoCardView> cards = digest.top10() == null ? List.of() : digest.top10();
            if (cards.isEmpty() || cards.stream().anyMatch(c -> c.kind() == CardKind.FULL)) {
                return;
            }
            alertOnce(
                    run,
                    ALL_SHORT_KEY,
                    AlertType.ALL_SHORT,
                    "오늘 소개 " + cards.size()
                            + "개가 모두 짧은 소개입니다. 메일은 그대로 보냅니다. Anthropic API 키·GitHub 토큰·AI 비용 한도를 확인해 주세요.");
        } catch (RuntimeException e) {
            log.error("{} 전체 소개 0개 확인 실패 ({}). 발송은 그대로 진행한다", run.getRunDate(), LogSafe.describe(e));
        }
    }

    /** {@code run_alert}에 먼저 기록·커밋하고, 넣었을 때만 보낸다. 보내기에 실패해도 기록은 남아 다시 보내지 않는다. */
    private void alertOnce(DailyRun run, String key, AlertType type, String message) {
        boolean first;
        try {
            first = runAlerts.markIfAbsent(run.getId(), key, clock.instant());
        } catch (RuntimeException e) {
            log.error("운영자 알림 {} 기록 실패 ({}, {}). 보내지 않는다", key, run.getRunDate(), LogSafe.describe(e));
            return;
        }
        if (first) {
            alert(type, run.getRunDate(), message);
        }
    }

    private void alert(AlertType type, LocalDate runDate, String message) {
        try {
            alerts.sendAlert(type, runDate, message);
        } catch (RuntimeException e) {
            log.error("운영자 알림 {}을 보내지 못함 ({}). 다시 보내지 않는다", type, runDate, e);
        }
    }
}
