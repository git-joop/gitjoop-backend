package com.gitjoop.batch.admin;

import static com.gitjoop.core.run.DailyRunStatus.SENDING;
import static com.gitjoop.core.run.DailyRunStatus.SEND_MISSED;
import static com.gitjoop.core.run.DailyRunStatus.SENT;

import com.gitjoop.batch.analyze.Reanalyzer;
import com.gitjoop.batch.schedule.DailyBatchRunner;
import com.gitjoop.batch.schedule.DailyBatchRunner.LockOwner;
import com.gitjoop.batch.schedule.DailyRunTransitions;
import com.gitjoop.core.config.CoreConfiguration;
import com.gitjoop.core.digest.DigestService;
import com.gitjoop.core.intro.Introduction;
import com.gitjoop.core.intro.IntroductionRepository;
import com.gitjoop.core.log.LogSafe;
import com.gitjoop.core.port.AdminBatchPort;
import com.gitjoop.core.port.AdminPrompt;
import com.gitjoop.core.port.BatchStartResult;
import com.gitjoop.core.port.PreviewResendResult;
import com.gitjoop.core.port.ReanalyzeResult;
import com.gitjoop.core.repo.RepoRepository;
import com.gitjoop.core.run.DailyRun;
import com.gitjoop.core.run.DailyRunStatus;
import com.gitjoop.mail.send.DailyMailService;
import java.time.Clock;
import java.time.LocalDate;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CancellationException;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.DisposableBean;
import org.springframework.stereotype.Component;

@Component
public class AdminBatchService implements AdminBatchPort, DisposableBean {

    private static final Logger log = LoggerFactory.getLogger(AdminBatchService.class);

    static final Set<DailyRunStatus> ALREADY_SENT = Set.of(SENT, SENDING);
    static final Set<DailyRunStatus> REANALYZABLE = Set.of(SENT, SEND_MISSED);

    private final DailyBatchRunner runner;
    private final DailyRunTransitions transitions;
    private final AdminBatchExecutor executor;
    private final Reanalyzer reanalyzer;
    private final RepoRepository repos;
    private final IntroductionRepository introductions;
    private final DigestService digests;
    private final DailyMailService mail;
    private final Clock clock;

    private @Nullable LocalDate adminRunning;

    public AdminBatchService(
            DailyBatchRunner runner,
            DailyRunTransitions transitions,
            AdminBatchExecutor executor,
            Reanalyzer reanalyzer,
            RepoRepository repos,
            IntroductionRepository introductions,
            DigestService digests,
            DailyMailService mail,
            Clock clock) {
        this.runner = runner;
        this.transitions = transitions;
        this.executor = executor;
        this.reanalyzer = reanalyzer;
        this.repos = repos;
        this.introductions = introductions;
        this.digests = digests;
        this.mail = mail;
        this.clock = clock;
    }

    @Override
    public BatchStartResult startDailyBatch(LocalDate date) {
        LocalDate today = LocalDate.ofInstant(clock.instant(), CoreConfiguration.ZONE);
        if (date.isAfter(today)) {
            return BatchStartResult.FUTURE_DATE;
        }
        if (alreadySent(date)) {
            return BatchStartResult.ALREADY_SENT;
        }
        synchronized (this) {
            if (adminRunning != null) {
                return adminRunning.equals(date)
                        ? BatchStartResult.ALREADY_RUNNING
                        : BatchStartResult.OTHER_DATE_RUNNING;
            }
            if (!runner.tryLock(date, LockOwner.ADMIN_BATCH)) {
                return BatchStartResult.ALREADY_RUNNING;
            }
            adminRunning = date;
        }
        boolean handedOff = false;
        try {
            // 잡기 전에 정기 배치가 발송까지 갔을 수 있어 잡은 뒤 상태를 다시 읽는다.
            Optional<DailyRun> run = transitions.find(date);
            if (run.isPresent() && ALREADY_SENT.contains(run.get().getStatus())) {
                return BatchStartResult.ALREADY_SENT;
            }
            if (run.isPresent()
                    && DailyRunTransitions.REOPENABLE.contains(run.get().getStatus())
                    && transitions.reopenFinished(
                            Objects.requireNonNull(run.get().getId()), clock.instant())) {
                log.info("관리 배치 실행: {} 끝난 날({})을 다시 열었다", date, run.get().getStatus());
            }
            log.info("관리 배치 실행 시작: {}", date);
            executor.execute(() -> runDay(date));
            handedOff = true;
            return BatchStartResult.STARTED;
        } finally {
            if (!handedOff) {
                release(date);
            }
        }
    }

    private void runDay(LocalDate date) {
        try {
            DailyRunStatus status = runner.runDayLocked(date);
            log.info("관리 배치 실행 끝: {} 상태 {}", date, status);
        } catch (CancellationException e) {
            log.info("관리 배치 실행 중단(인터럽트): {}", date);
        } catch (RuntimeException e) {
            log.error("관리 배치 실행 실패: {}", date, e);
        } finally {
            release(date);
        }
    }

    private synchronized void release(LocalDate date) {
        runner.unlock(date, LockOwner.ADMIN_BATCH);
        if (date.equals(adminRunning)) {
            adminRunning = null;
        }
    }

    private boolean alreadySent(LocalDate date) {
        return transitions
                .find(date)
                .map(run -> ALREADY_SENT.contains(run.getStatus()))
                .orElse(false);
    }

    @Override
    public Set<LocalDate> runningDates() {
        return runner.runningDates();
    }

    @Override
    public ReanalyzeResult reanalyze(LocalDate date, String fullName) {
        Optional<DailyRun> run = transitions.find(date);
        Optional<Introduction> intro = run.flatMap(r -> introOf(r, fullName));
        if (intro.isEmpty()) {
            return ReanalyzeResult.NOT_FOUND;
        }
        if (!REANALYZABLE.contains(run.get().getStatus())) {
            return ReanalyzeResult.NOT_ALLOWED_STATUS;
        }
        long introId = Objects.requireNonNull(intro.get().getId());
        switch (reanalyzer.availability(introId)) {
            case NO_DETAIL -> {
                return ReanalyzeResult.NO_DETAIL;
            }
            case NOT_ANALYZABLE -> {
                return ReanalyzeResult.NOT_ANALYZABLE;
            }
            case READY -> {}
        }
        if (!runner.tryLock(date, LockOwner.REANALYZE)) {
            return ReanalyzeResult.BATCH_RUNNING;
        }
        try {
            // 잡기 전에 관리 배치 실행이 끝난 날을 다시 열었을 수 있어 잡은 뒤 다시 확인한다.
            DailyRunStatus status = transitions
                    .findById(Objects.requireNonNull(run.get().getId()))
                    .map(DailyRun::getStatus)
                    .orElse(null);
            if (status == null || !REANALYZABLE.contains(status)) {
                return ReanalyzeResult.NOT_ALLOWED_STATUS;
            }
            if (reanalyzer.overCostLimit(run.get().getId())) {
                return ReanalyzeResult.COST_LIMIT;
            }
            return switch (reanalyzer.reanalyze(introId)) {
                case DONE -> ReanalyzeResult.DONE;
                case AI_FAILED -> ReanalyzeResult.AI_FAILED;
            };
        } finally {
            runner.unlock(date, LockOwner.REANALYZE);
        }
    }

    private Optional<Introduction> introOf(DailyRun run, String fullName) {
        return repos.findBestByFullNameIgnoreCase(fullName)
                .flatMap(repo ->
                        introductions.findOfRunForRepo(run, repo).stream().findFirst());
    }

    @Override
    public PreviewResendResult resendPreview(LocalDate date) {
        Optional<DailyRun> run = transitions.find(date);
        if (run.isEmpty()) {
            return PreviewResendResult.NOT_FOUND;
        }
        if (run.get().getSubject() == null) {
            return PreviewResendResult.NOT_PREPARED;
        }
        try {
            mail.sendPreview(digests.build(run.get()));
            log.info("미리보기 다시 보내기: {} 운영자 주소로 1통", date);
            return PreviewResendResult.SENT;
        } catch (RuntimeException e) {
            log.warn("미리보기 다시 보내기 실패: {} ({})", date, LogSafe.describe(e));
            return PreviewResendResult.FAILED;
        }
    }

    @Override
    public Optional<AdminPrompt> analysisInput(LocalDate date, String fullName) {
        return transitions
                .find(date)
                .flatMap(run -> introOf(run, fullName))
                .flatMap(intro -> reanalyzer.request(Objects.requireNonNull(intro.getId())))
                .map(request -> new AdminPrompt(request.systemPrompt(), request.userPrompt()));
    }

    @Override
    public void destroy() {
        // 이 빈이 DB·단계 빈보다 먼저 닫혀야 실행 중인 단계를 인터럽트하고 기다릴 수 있다.
        executor.close();
    }
}
