package com.gitjoop.batch.schedule;

import static com.gitjoop.core.run.DailyRunStatus.ANALYZING;
import static com.gitjoop.core.run.DailyRunStatus.COLLECTING;
import static com.gitjoop.core.run.DailyRunStatus.COLLECT_FAILED;
import static com.gitjoop.core.run.DailyRunStatus.FETCHING_DETAIL;
import static com.gitjoop.core.run.DailyRunStatus.READY;
import static com.gitjoop.core.run.DailyRunStatus.SELECTING;
import static com.gitjoop.core.run.DailyRunStatus.SENDING;
import static com.gitjoop.core.run.DailyRunStatus.SEND_MISSED;

import com.gitjoop.batch.collect.CollectStep;
import com.gitjoop.batch.schedule.DailyRunTransitions.SendFinish;
import com.gitjoop.core.intro.EntryKind;
import com.gitjoop.core.intro.IntroVolume;
import com.gitjoop.core.intro.Introduction;
import com.gitjoop.core.intro.IntroductionRepository;
import com.gitjoop.core.log.LogSafe;
import com.gitjoop.core.ops.DailyOpsStats;
import com.gitjoop.core.port.AlertType;
import com.gitjoop.core.run.DailyRun;
import com.gitjoop.core.run.DailyRunStatus;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.EnumSet;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CancellationException;
import java.util.concurrent.ConcurrentHashMap;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

@Component
public class DailyBatchRunner {

    private static final Logger log = LoggerFactory.getLogger(DailyBatchRunner.class);

    static final Set<DailyRunStatus> NOT_YET_SENDING =
            EnumSet.of(COLLECTING, SELECTING, FETCHING_DETAIL, ANALYZING, READY);

    static final Set<DailyRunStatus> STEP_FAILED_ALERT = EnumSet.of(SELECTING, FETCHING_DETAIL, ANALYZING);

    static final String ALL_SHORT_KEY = "ALL_SHORT";
    static final String STEP_FAILED_KEY_PREFIX = "STEP_FAILED:";

    private final DailySteps steps;
    private final DailyRunTransitions transitions;
    private final DailyRunAlerts alerts;
    private final IntroductionRepository introductions;
    private final BatchTimeRules times;
    private final BatchStartCheck startCheck;
    private final DailyOpsStats opsStats;
    private final DailyRunLocks locks = new DailyRunLocks();
    private final StepFailureCounter failures = new StepFailureCounter();
    private final Set<Long> completedSends = ConcurrentHashMap.newKeySet();

    public enum LockOwner {
        SCHEDULED,
        ADMIN_BATCH,
        REANALYZE
    }

    public DailyBatchRunner(
            DailySteps steps,
            DailyRunTransitions transitions,
            DailyRunAlerts alerts,
            IntroductionRepository introductions,
            BatchTimeRules times,
            BatchStartCheck startCheck,
            DailyOpsStats opsStats) {
        this.steps = steps;
        this.transitions = transitions;
        this.alerts = alerts;
        this.introductions = introductions;
        this.times = times;
        this.startCheck = startCheck;
        this.opsStats = opsStats;
    }

    public boolean tryLock(LocalDate runDate, LockOwner owner) {
        return locks.tryLock(runDate, owner);
    }

    public void unlock(LocalDate runDate, LockOwner owner) {
        locks.unlock(runDate, owner);
    }

    public Set<LocalDate> runningDates() {
        return locks.runningDates();
    }

    @Nullable LockOwner lockOwner(LocalDate runDate) {
        return locks.owner(runDate);
    }

    public void tick() {
        checkClock();
        finishStuckSends();
        advanceToday();
    }

    public void checkClock() {
        Instant now = times.now();
        LocalDateTime local = BatchTimeRules.local(now);
        LocalDate today = local.toLocalDate();
        Optional<DailyRun> run = transitions.find(today);
        if (run.isEmpty()) {
            if (local.isBefore(times.collectStart(today))) {
                return;
            }
            if (local.isBefore(times.collectDeadline(today))) {
                if (transitions.createCollectingIfAbsent(today, now)) {
                    log.info("하루 배치 시작: {}", today);
                    startCheck.start(today);
                }
            } else if (transitions.createMissed(today, now)) {
                log.warn(
                        "수집 놓침: {} {}까지 수집을 시작하지 못함",
                        today,
                        times.collectDeadline(today).toLocalTime());
                alerts.alert(
                        AlertType.COLLECT_MISSED,
                        today,
                        times.collectDeadline() + "까지 Trending 수집을 시작하지 못했습니다. 그날은 분석·발송을 하지 않습니다.");
            }
            return;
        }
        if (times.sendWindowClosed(today, local)) {
            long runId = Objects.requireNonNull(run.get().getId());
            locks.unlessHeldBy(
                            today,
                            LockOwner.ADMIN_BATCH,
                            () -> Optional.ofNullable(transitions.transition(runId, NOT_YET_SENDING, SEND_MISSED, now)))
                    .ifPresent(before -> sendMissed(today, before));
        }
    }

    private void markSendMissed(long runId, LocalDate runDate, Instant now) {
        DailyRunStatus before = transitions.transition(runId, NOT_YET_SENDING, SEND_MISSED, now);
        if (before != null) {
            sendMissed(runDate, before);
        }
    }

    private void sendMissed(LocalDate runDate, DailyRunStatus before) {
        log.warn("발송 놓침: {} {}까지 발송을 시작하지 못함 (그때 상태 {})", runDate, times.sendDeadline(), before);
        alerts.alert(
                AlertType.SEND_MISSED,
                runDate,
                times.sendDeadline() + "까지 발송을 시작하지 못했습니다(그때 상태 " + before + "). 그날 메일은 보내지 않습니다.");
    }

    public void finishStuckSends() {
        for (DailyRun run : transitions.findAllByStatus(SENDING)) {
            LocalDate runDate = run.getRunDate();
            if (!tryLock(runDate, LockOwner.SCHEDULED)) {
                continue;
            }
            try {
                finishSend(run);
            } finally {
                unlock(runDate, LockOwner.SCHEDULED);
            }
        }
    }

    private void finishSend(DailyRun run) {
        long runId = Objects.requireNonNull(run.getId());
        SendReport report;
        try {
            report = transitions.finishSend(runId, completedSends.contains(runId), times.now());
        } catch (RuntimeException e) {
            log.error("{} 발송 끝내기 실패 ({}). 발송 단계는 다시 부르지 않고 다음 tick에서 다시 끝낸다", run.getRunDate(), LogSafe.describe(e));
            return;
        }
        completedSends.remove(runId);
        if (report.finish() == SendFinish.INTERRUPTED) {
            log.warn("발송 중단: {} 보내지 못한 발송 행이 남았다", run.getRunDate());
        }
        SendResultAlert.of(report).ifPresent(alert -> alerts.alert(alert.type(), run.getRunDate(), alert.message()));
        if (report.finish() != SendFinish.NOT_SENDING) {
            opsStats.sendFinished(run.getRunDate(), report.failures().size());
        }
    }

    public void advanceToday() {
        LocalDate today = times.today();
        Optional<DailyRun> run = transitions.find(today);
        if (run.isEmpty()) {
            return;
        }
        if (!tryLock(today, LockOwner.SCHEDULED)) {
            log.debug("{} 날짜를 다른 실행({})이 잡고 있어 정기 배치 단계를 부르지 않는다", today, lockOwner(today));
            return;
        }
        try {
            advance(Objects.requireNonNull(run.get().getId()), true);
        } finally {
            unlock(today, LockOwner.SCHEDULED);
        }
    }

    public @Nullable DailyRunStatus runDay(LocalDate runDate) {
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

    public DailyRunStatus runDayLocked(LocalDate runDate) {
        if (lockOwner(runDate) != LockOwner.ADMIN_BATCH) {
            throw new IllegalStateException("관리 배치 실행이 날짜를 잡고 있지 않다: " + runDate);
        }
        DailyRun run = transitions.createCollecting(runDate, times.now());
        advance(Objects.requireNonNull(run.getId()), false);
        return transitions.findById(run.getId()).map(DailyRun::getStatus).orElseThrow();
    }

    private void advance(long runId, boolean timed) {
        while (!Thread.currentThread().isInterrupted()) {
            DailyRun run = transitions.findById(runId).orElse(null);
            if (run == null) {
                return;
            }
            DailyRunStatus status = run.getStatus();
            if (timed && NOT_YET_SENDING.contains(status) && times.sendWindowClosed(run.getRunDate())) {
                markSendMissed(runId, run.getRunDate(), times.now());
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
            failures.clear(runId, status);
            if (!next) {
                return;
            }
        }
    }

    private void stepFailed(DailyRun run, DailyRunStatus status, RuntimeException e) {
        int count = failures.countFailure(Objects.requireNonNull(run.getId()), status);
        String causes = LogSafe.describe(e);
        if (count == 1) {
            log.error("{} {} 단계 실패. 상태를 그대로 두고 다음 tick에서 다시 부른다", run.getRunDate(), status, e);
        } else {
            log.warn("{} {} 단계 실패 {}번째 ({})", run.getRunDate(), status, count, causes);
        }
        if (STEP_FAILED_ALERT.contains(status)) {
            alerts.alertOnce(
                    run,
                    STEP_FAILED_KEY_PREFIX + status,
                    AlertType.STEP_FAILED,
                    status + " 단계가 실패했습니다 ("
                            + causes + "). 상태를 그대로 두고 다음 tick에서 다시 시도합니다. " + times.sendDeadline()
                            + "까지 발송을 시작하지 못하면 발송 놓침 알림이 갑니다.");
        }
    }

    private boolean step(DailyRun run, DailyRunStatus status, boolean timed) {
        long id = Objects.requireNonNull(run.getId());
        return switch (status) {
            case COLLECTING -> collect(run);
            case SELECTING -> {
                steps.select().run(id);
                yield transitions.transition(id, SELECTING, FETCHING_DETAIL, times.now());
            }
            case FETCHING_DETAIL -> {
                steps.detail().run(id);
                yield transitions.transition(id, FETCHING_DETAIL, ANALYZING, times.now());
            }
            case ANALYZING -> {
                steps.analyze().run(id, timed);
                steps.prepare().run(id);
                boolean ready = transitions.transition(id, ANALYZING, READY, times.now());
                if (ready) {
                    checkAllShort(run);
                }
                yield ready;
            }
            case READY -> send(run, timed);
            default -> false;
        };
    }

    private boolean collect(DailyRun run) {
        CollectStep.Result result;
        try {
            result = steps.collect().run(Objects.requireNonNull(run.getId()));
        } catch (CancellationException e) {
            throw e;
        } catch (RuntimeException e) {
            log.error("{} 수집 단계 예외. 재시도하지 않고 수집 실패로 처리", run.getRunDate(), e);
            result = CollectStep.Result.FAILED;
        }
        Instant now = times.now();
        if (result == CollectStep.Result.SUCCESS) {
            return transitions.transition(Objects.requireNonNull(run.getId()), COLLECTING, SELECTING, now);
        }
        if (transitions.transition(Objects.requireNonNull(run.getId()), COLLECTING, COLLECT_FAILED, now)) {
            alerts.alert(AlertType.COLLECT_FAILED, run.getRunDate(), "Trending 수집에 실패했습니다. 그날은 분석·발송을 하지 않습니다.");
        }
        return false;
    }

    private boolean send(DailyRun run, boolean timed) {
        Instant now = times.now();
        if (timed && times.beforeSendAt(run.getRunDate(), now)) {
            return false;
        }
        if (!transitions.transition(Objects.requireNonNull(run.getId()), READY, SENDING, now)) {
            return false;
        }
        completedSends.remove(run.getId());
        try {
            steps.send().run(run.getId());
            completedSends.add(run.getId());
        } catch (CancellationException e) {
            throw e;
        } catch (RuntimeException e) {
            log.error("{} 발송 단계 예외. 다시 부르지 않고 발송을 끝낸다", run.getRunDate(), e);
        }
        finishSend(run);
        return false;
    }

    private void checkAllShort(DailyRun run) {
        try {
            DailyRun ready =
                    transitions.findById(Objects.requireNonNull(run.getId())).orElse(run);
            List<Introduction> fresh = introductions.findByRunOrderByRankAsc(ready).stream()
                    .filter(i -> i.getEntryKind() != EntryKind.STAYING)
                    .toList();
            if (fresh.isEmpty() || fresh.stream().anyMatch(i -> i.effectiveVolume() != IntroVolume.SHORT)) {
                return;
            }
            alerts.alertOnce(
                    run,
                    ALL_SHORT_KEY,
                    AlertType.ALL_SHORT,
                    "오늘 새로 들어온 저장소 " + fresh.size()
                            + "개가 모두 짧은 소개입니다. 메일은 그대로 보냅니다. Anthropic API 키·GitHub 토큰·AI 비용 한도를 확인해 주세요.");
        } catch (RuntimeException e) {
            log.error("{} 전체 소개 0개 확인 실패 ({}). 발송은 그대로 진행한다", run.getRunDate(), LogSafe.describe(e));
        }
    }
}
