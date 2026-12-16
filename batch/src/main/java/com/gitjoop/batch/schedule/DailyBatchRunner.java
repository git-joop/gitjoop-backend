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
import com.gitjoop.core.intro.EntryKind;
import com.gitjoop.core.intro.IntroVolume;
import com.gitjoop.core.intro.Introduction;
import com.gitjoop.core.intro.IntroductionRepository;
import com.gitjoop.core.log.LogSafe;
import com.gitjoop.core.port.AlertType;
import com.gitjoop.core.port.OperatorAlertPort;
import com.gitjoop.core.run.DailyRun;
import com.gitjoop.core.run.DailyRunStatus;
import com.gitjoop.core.run.RunAlertRepository;
import com.gitjoop.mail.check.IntegrationCheckService;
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
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CancellationException;
import java.util.concurrent.RejectedExecutionException;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;

@Component
public class DailyBatchRunner {

    private static final Logger log = LoggerFactory.getLogger(DailyBatchRunner.class);

    static final Duration START_GRACE = Duration.ofMinutes(5);

    static final Set<DailyRunStatus> NOT_YET_SENDING =
            EnumSet.of(COLLECTING, SELECTING, FETCHING_DETAIL, ANALYZING, READY);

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
    private final IntroductionRepository introductions;
    private final Clock clock;
    private final LocalTime collectAt;
    private final LocalTime sendAt;
    private final ObjectProvider<IntegrationCheckService> integrationCheck;
    private final BatchStartCheckExecutor startCheckExecutor;

    public enum LockOwner {
        SCHEDULED,
        ADMIN_BATCH,
        REANALYZE
    }

    private final Map<LocalDate, LockOwner> locks = new HashMap<>();

    private @Nullable FailureStreak streak;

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
            IntroductionRepository introductions,
            Clock clock,
            GitjoopProperties properties,
            ObjectProvider<IntegrationCheckService> integrationCheck,
            BatchStartCheckExecutor startCheckExecutor) {
        this.collectStep = collectStep;
        this.selectStep = selectStep;
        this.detailStep = detailStep;
        this.analyzeStep = analyzeStep;
        this.prepareStep = prepareStep;
        this.sendStep = sendStep;
        this.transitions = transitions;
        this.alerts = alerts;
        this.runAlerts = runAlerts;
        this.introductions = introductions;
        this.clock = clock;
        this.collectAt = properties.schedule().collectAt();
        this.sendAt = properties.schedule().sendAt();
        this.integrationCheck = integrationCheck;
        this.startCheckExecutor = startCheckExecutor;
    }

    public boolean tryLock(LocalDate runDate, LockOwner owner) {
        synchronized (locks) {
            return locks.putIfAbsent(runDate, owner) == null;
        }
    }

    public void unlock(LocalDate runDate, LockOwner owner) {
        synchronized (locks) {
            locks.remove(runDate, owner);
        }
    }

    public Set<LocalDate> runningDates() {
        synchronized (locks) {
            return Set.copyOf(locks.keySet());
        }
    }

    @Nullable LockOwner lockOwner(LocalDate runDate) {
        synchronized (locks) {
            return locks.get(runDate);
        }
    }

    public void tick() {
        checkClock();
        advanceToday();
    }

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
                if (transitions.createCollectingIfAbsent(today, now)) {
                    log.info("하루 배치 시작: {}", today);
                    startIntegrationCheck(today);
                }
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
            DailyRunStatus before;
            synchronized (locks) {
                // 관리 배치 실행이 다시 연 날을 SEND_MISSED로 덮지 않게 판단과 전이를 잠금 안에서 한다.
                if (locks.get(today) == LockOwner.ADMIN_BATCH) {
                    return;
                }
                before = transitions.transition(
                        Objects.requireNonNull(run.get().getId()), NOT_YET_SENDING, SEND_MISSED, now);
            }
            if (before != null) {
                sendMissed(today, before);
            }
        }
    }

    private void startIntegrationCheck(LocalDate runDate) {
        IntegrationCheckService check = integrationCheck.getIfAvailable();
        if (check == null) {
            return;
        }
        try {
            startCheckExecutor.execute(() -> checkIntegrations(check, runDate));
        } catch (RejectedExecutionException e) {
            log.warn("배치 시작 외부 연동 확인을 시작하지 못함 ({}): 앱이 닫히는 중", runDate);
        }
    }

    private static void checkIntegrations(IntegrationCheckService check, LocalDate runDate) {
        try {
            check.checkOnBatchStart(runDate);
        } catch (RuntimeException e) {
            log.error("배치 시작 외부 연동 확인 실패 ({}, {})", runDate, LogSafe.describe(e));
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

    public void recoverInterruptedSend() {
        Instant now = clock.instant();
        for (DailyRun run : transitions.findAllByStatus(SENDING)) {
            finishInterrupted(run, now, "앱이 다시 시작될 때 발송 중이었습니다.");
        }
    }

    private void finishInterrupted(DailyRun run, Instant now, String why) {
        if (transitions.finishInterrupted(Objects.requireNonNull(run.getId()), now)) {
            log.warn("발송 중단: {} {}", run.getRunDate(), why);
            alert(AlertType.SEND_INTERRUPTED, run.getRunDate(), why + " 남은 구독자에게는 그날 보내지 않습니다.");
        }
    }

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
        DailyRun run = transitions.createCollecting(runDate, clock.instant());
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

    private void stepFailed(DailyRun run, DailyRunStatus status, RuntimeException e) {
        int count = countFailure(Objects.requireNonNull(run.getId()), status);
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

    private synchronized void clearStreak(long runId, DailyRunStatus status) {
        FailureStreak s = streak;
        if (s != null && s.runId() == runId && s.status() == status) {
            streak = null;
        }
    }

    private boolean step(DailyRun run, DailyRunStatus status, boolean timed) {
        long id = Objects.requireNonNull(run.getId());
        return switch (status) {
            case COLLECTING -> collect(run);
            case SELECTING -> {
                selectStep.run(id);
                yield transitions.transition(id, SELECTING, FETCHING_DETAIL, clock.instant());
            }
            case FETCHING_DETAIL -> {
                detailStep.run(id);
                yield transitions.transition(id, FETCHING_DETAIL, ANALYZING, clock.instant());
            }
            case ANALYZING -> {
                analyzeStep.run(id, timed);
                prepareStep.run(id);
                boolean ready = transitions.transition(id, ANALYZING, READY, clock.instant());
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
            result = collectStep.run(Objects.requireNonNull(run.getId()));
        } catch (CancellationException e) {
            throw e;
        } catch (RuntimeException e) {
            log.error("{} 수집 단계 예외. 재시도하지 않고 수집 실패로 처리", run.getRunDate(), e);
            result = CollectStep.Result.FAILED;
        }
        Instant now = clock.instant();
        if (result == CollectStep.Result.SUCCESS) {
            return transitions.transition(Objects.requireNonNull(run.getId()), COLLECTING, SELECTING, now);
        }
        if (transitions.transition(Objects.requireNonNull(run.getId()), COLLECTING, COLLECT_FAILED, now)) {
            alert(AlertType.COLLECT_FAILED, run.getRunDate(), "Trending 수집에 실패했습니다. 그날은 분석·발송을 하지 않습니다.");
        }
        return false;
    }

    private boolean send(DailyRun run, boolean timed) {
        Instant now = clock.instant();
        if (timed
                && LocalDateTime.ofInstant(now, CoreConfiguration.ZONE)
                        .isBefore(run.getRunDate().atTime(sendAt))) {
            return false;
        }
        if (!transitions.transition(Objects.requireNonNull(run.getId()), READY, SENDING, now)) {
            return false;
        }
        try {
            sendStep.run(run.getId());
        } catch (CancellationException e) {
            throw e;
        } catch (RuntimeException e) {
            log.error("{} 발송 단계 예외. 발송 도중 중단으로 끝낸다", run.getRunDate(), e);
            finishInterrupted(run, clock.instant(), "발송 단계가 오류로 멈췄습니다.");
            return false;
        }
        transitions.transition(run.getId(), SENDING, SENT, clock.instant());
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
            alertOnce(
                    run,
                    ALL_SHORT_KEY,
                    AlertType.ALL_SHORT,
                    "오늘 새로 들어온 레포 " + fresh.size()
                            + "개가 모두 짧은 소개입니다. 메일은 그대로 보냅니다. Anthropic API 키·GitHub 토큰·AI 비용 한도를 확인해 주세요.");
        } catch (RuntimeException e) {
            log.error("{} 전체 소개 0개 확인 실패 ({}). 발송은 그대로 진행한다", run.getRunDate(), LogSafe.describe(e));
        }
    }

    private void alertOnce(DailyRun run, String key, AlertType type, String message) {
        boolean first;
        try {
            first = runAlerts.markIfAbsent(Objects.requireNonNull(run.getId()), key, clock.instant());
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
