package com.gitjoop.batch.admin;

import static com.gitjoop.core.run.DailyRunStatus.SENDING;
import static com.gitjoop.core.run.DailyRunStatus.SEND_MISSED;
import static com.gitjoop.core.run.DailyRunStatus.SENT;

import com.gitjoop.batch.analyze.AnalysisPrompt;
import com.gitjoop.batch.analyze.Reanalyzer;
import com.gitjoop.batch.schedule.DailyBatchRunner;
import com.gitjoop.batch.schedule.DailyBatchRunner.LockOwner;
import com.gitjoop.batch.schedule.DailyRunTransitions;
import com.gitjoop.core.config.CoreConfiguration;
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
import com.gitjoop.core.view.digest.DigestService;
import com.gitjoop.mail.send.DailyMailService;
import java.time.Clock;
import java.time.LocalDate;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CancellationException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.DisposableBean;
import org.springframework.stereotype.Component;

/**
 * 관리 페이지의 실행 (02-architecture.md §6.5 "실행", F-037~F-039). {@link AdminBatchPort} 구현.
 *
 * <ul>
 *   <li><b>배치 실행</b>: 요청 스레드에서 날짜를 {@link LockOwner#ADMIN_BATCH}로 잡고, 끝난 날이면 다시 연 뒤
 *       {@link AdminBatchExecutor}에서 {@link DailyBatchRunner#runDayLocked}(시각 규칙·07:50 마감 없이 끝까지)를 돌린다.
 *       관리 실행은 앱 전체에서 한 번에 하나다. 실행이 끝나거나 예외가 나면 날짜를 놓는다.</li>
 *   <li><b>다시 분석</b>: 날짜를 {@link LockOwner#REANALYZE}로 잡고 요청 스레드에서 AI를 1번 부른다({@link Reanalyzer}).
 *       운영자 알림은 보내지 않는다.</li>
 *   <li><b>미리보기 다시 보내기</b>: 그날 메일을 지금 다시 조립해 운영자 주소에만 1통. {@code delivery} 행을 만들지 않는다.
 *       이 클래스는 이메일을 다루는 코드로 보고, 예외 로그는 클래스 이름 사슬만 남긴다(§4.3).</li>
 * </ul>
 * 앱이 닫힐 때({@link #destroy()}) 실행기를 먼저 닫는다: 이 빈이 DB·단계 빈보다 먼저 닫히므로 실행 중인 단계가 DB를 쓰는 동안
 * 인터럽트하고 기다릴 수 있다.
 */
@Component
public class AdminBatchService implements AdminBatchPort, DisposableBean {

    private static final Logger log = LoggerFactory.getLogger(AdminBatchService.class);

    /** 이미 발송했거나 발송 중인 날 (배치 실행 거절). */
    static final Set<DailyRunStatus> ALREADY_SENT = Set.of(SENT, SENDING);
    /** 다시 분석할 수 있는 그날 상태 (F-038). */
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

    /** 지금 도는 관리 배치 실행의 날짜. 없으면 null. {@code this}로 지킨다. */
    private LocalDate adminRunning;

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

    // ── 배치 실행 (F-037) ─────────────────────────────────────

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
                return BatchStartResult.ALREADY_RUNNING; // 정기 배치·다시 분석이 그 날짜를 돌리는 중
            }
            adminRunning = date;
        }
        boolean handedOff = false;
        try {
            // 잡은 뒤 상태를 다시 읽어 판단한다 (잡기 전에 정기 배치가 발송까지 갔을 수 있음)
            Optional<DailyRun> run = transitions.find(date);
            if (run.isPresent() && ALREADY_SENT.contains(run.get().getStatus())) {
                return BatchStartResult.ALREADY_SENT;
            }
            if (run.isPresent()
                    && DailyRunTransitions.REOPENABLE.contains(run.get().getStatus())
                    && transitions.reopenFinished(run.get().getId(), clock.instant())) {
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

    /** 실행 스레드에서 돈다. 끝나거나 예외가 나면 날짜를 놓는다. */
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

    // ── 다시 분석 (F-038) ─────────────────────────────────────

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
        long introId = intro.get().getId();
        if (reanalyzer.request(introId).isEmpty()) {
            return ReanalyzeResult.NO_DETAIL;
        }
        if (!runner.tryLock(date, LockOwner.REANALYZE)) {
            return ReanalyzeResult.BATCH_RUNNING;
        }
        try {
            // 잡은 뒤 다시 확인: 잡기 전에 관리 배치 실행이 끝난 날을 다시 열었을 수 있음
            DailyRunStatus status = transitions
                    .findById(run.get().getId())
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

    /** 그날 그 레포(대소문자 무시)의 소개 행. 이름은 관리 조회 서비스와 같은 방법으로 찾는다. */
    private Optional<Introduction> introOf(DailyRun run, String fullName) {
        return repos.findBestByFullNameIgnoreCase(fullName)
                .flatMap(repo ->
                        introductions.findOfRunForRepo(run, repo).stream().findFirst());
    }

    // ── 미리보기 다시 보내기 (F-039) ──────────────────────────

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
            log.warn("미리보기 다시 보내기 실패: {} ({})", date, LogSafe.describe(e)); // 주소가 든 메시지는 남기지 않음 (§4.3)
            return PreviewResendResult.FAILED;
        }
    }

    // ── AI 입력 (A4) ──────────────────────────────────────────

    @Override
    public Optional<AdminPrompt> analysisInput(LocalDate date, String fullName) {
        return transitions
                .find(date)
                .flatMap(run -> introOf(run, fullName))
                .flatMap(intro -> reanalyzer.request(intro.getId()))
                .map(request -> new AdminPrompt(AnalysisPrompt.SYSTEM_PROMPT, request.userPrompt()));
    }

    /** 앱 종료: 관리 배치 실행 스레드를 인터럽트하고 최대 30초 기다린다. */
    @Override
    public void destroy() {
        executor.close();
    }
}
