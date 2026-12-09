package com.gitjoop.core.admin;

import com.gitjoop.core.config.CoreConfiguration;
import com.gitjoop.core.config.GitjoopProperties;
import com.gitjoop.core.config.RunEnvironment;
import com.gitjoop.core.delivery.DeliveryCount;
import com.gitjoop.core.delivery.DeliveryRepository;
import com.gitjoop.core.intro.IntroCount;
import com.gitjoop.core.intro.IntroVolume;
import com.gitjoop.core.intro.Introduction;
import com.gitjoop.core.intro.IntroductionRepository;
import com.gitjoop.core.intro.ShortReason;
import com.gitjoop.core.port.AdminPrompt;
import com.gitjoop.core.repo.Repo;
import com.gitjoop.core.repo.RepoDetailSnapshot;
import com.gitjoop.core.repo.RepoDetailSnapshotRepository;
import com.gitjoop.core.repo.RepoRepository;
import com.gitjoop.core.run.DailyRun;
import com.gitjoop.core.run.DailyRunRepository;
import com.gitjoop.core.run.DailyRunStatus;
import com.gitjoop.core.run.RunAlert;
import com.gitjoop.core.run.RunAlertRepository;
import com.gitjoop.core.trending.TrendingSnapshot;
import com.gitjoop.core.trending.TrendingSnapshotRepository;
import com.gitjoop.core.view.DigestView;
import com.gitjoop.core.view.admin.AdminAnalysisInputView;
import com.gitjoop.core.view.admin.AdminConfirmView;
import com.gitjoop.core.view.admin.AdminHeaderView;
import com.gitjoop.core.view.admin.AdminRepoView;
import com.gitjoop.core.view.admin.AdminRunDetailView;
import com.gitjoop.core.view.admin.AdminRunListView;
import com.gitjoop.core.view.admin.AdminRunRowView;
import com.gitjoop.core.view.admin.AdminSecretView;
import com.gitjoop.core.view.admin.AdminSettingsView;
import com.gitjoop.core.view.digest.DigestService;
import com.gitjoop.core.view.format.DisplayText;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.core.env.Environment;
import org.springframework.data.domain.Limit;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 관리 페이지 조회 (02-architecture.md §6.5 "조회", F-034~F-036). 컨트롤러(BE-041)는 이 서비스와 {@code AdminBatchPort}만
 * 부르고, "지금 도는 날짜"({@code AdminBatchPort.runningDates()})를 받아 이 서비스에 넘긴다. 읽기만 한다.
 *
 * <p>A1은 행 수와 상관없이 표마다 한 번씩 묶어 읽는다: 날({@code daily_run}), 수집 기록, 소개 행 개수·비용 집계, 발송 행 개수
 * 집계, 알림 기록 — SQL 문 5개.
 */
@Service
public class AdminQueryService {

    /** A1에 보이는 최대 행 수 (02-architecture.md §6.5). */
    public static final int RUN_LIST_LIMIT = 60;

    /** 관리 경로 앞부분. */
    private static final String ADMIN = "/admin";

    private static final Set<DailyRunStatus> REANALYZABLE = Set.of(DailyRunStatus.SENT, DailyRunStatus.SEND_MISSED);
    private static final Set<DailyRunStatus> NOT_RUNNABLE = Set.of(DailyRunStatus.SENT, DailyRunStatus.SENDING);

    private final DailyRunRepository runs;
    private final IntroductionRepository introductions;
    private final DeliveryRepository deliveries;
    private final TrendingSnapshotRepository snapshots;
    private final RepoDetailSnapshotRepository details;
    private final RunAlertRepository alerts;
    private final RepoRepository repos;
    private final DigestService digests;
    private final GitjoopProperties properties;
    private final RunEnvironment runEnvironment;
    private final Environment environment;
    private final Clock clock;

    public AdminQueryService(
            DailyRunRepository runs,
            IntroductionRepository introductions,
            DeliveryRepository deliveries,
            TrendingSnapshotRepository snapshots,
            RepoDetailSnapshotRepository details,
            RunAlertRepository alerts,
            RepoRepository repos,
            DigestService digests,
            GitjoopProperties properties,
            RunEnvironment runEnvironment,
            Environment environment,
            Clock clock) {
        this.runs = runs;
        this.introductions = introductions;
        this.deliveries = deliveries;
        this.snapshots = snapshots;
        this.details = details;
        this.alerts = alerts;
        this.repos = repos;
        this.digests = digests;
        this.properties = properties;
        this.runEnvironment = runEnvironment;
        this.environment = environment;
        this.clock = clock;
    }

    // ── 공통 머리 ─────────────────────────────────────────────

    /** 모든 관리 화면의 {@code admin} (F-034). */
    @Transactional(readOnly = true)
    public AdminHeaderView header() {
        return new AdminHeaderView(runEnvironment, runEnvironment.label(), runEnvironment == RunEnvironment.PRODUCTION);
    }

    // ── A1 ────────────────────────────────────────────────────

    /** A1: 최근 60행, 날짜 최신순. {@code running}에 있는 날짜의 행만 {@code running = true}. */
    @Transactional(readOnly = true)
    public AdminRunListView runList(Set<LocalDate> running) {
        List<DailyRun> latest = runs.findAllByOrderByRunDateDesc(Limit.of(RUN_LIST_LIMIT));
        return new AdminRunListView(rows(latest, running), today().toString());
    }

    // ── A2 ────────────────────────────────────────────────────

    /** A2: 그날 요약과 소개 행(순위순). 행이 없는 날도 빈 상세를 돌려준다. */
    @Transactional(readOnly = true)
    public AdminRunDetailView runDetail(LocalDate date, Set<LocalDate> running) {
        boolean isRunning = running.contains(date);
        Optional<DailyRun> found = runs.findByRunDate(date);
        if (found.isEmpty()) {
            AdminRunRowView summary = new AdminRunRowView(
                    date,
                    DisplayText.dateLabel(date),
                    runUrl(date),
                    null,
                    AdminText.NO_RECORD,
                    isRunning,
                    AdminText.NOT_COLLECTED,
                    0,
                    0,
                    null,
                    AdminText.ZERO_COST,
                    AdminText.NOT_SENT,
                    false,
                    List.of());
            return new AdminRunDetailView(summary, false, List.of(), null, false, batchRunnable(date, null, isRunning));
        }
        DailyRun run = found.get();
        AdminRunRowView summary = rows(List.of(run), running).getFirst();
        List<Introduction> intros = introductions.findByRunOrderByRankAsc(run);
        Map<Long, RepoDetailSnapshot> detailByRepo = details.findByRun(run).stream()
                .collect(Collectors.toMap(s -> s.getRepo().getId(), Function.identity(), (a, b) -> a));
        boolean statusAllowsReanalyze = REANALYZABLE.contains(run.getStatus());
        List<AdminRepoView> repoViews = intros.stream()
                .map(i -> repoView(date, i, detailByRepo.get(i.getRepo().getId()), statusAllowsReanalyze))
                .toList();
        return new AdminRunDetailView(
                summary,
                true,
                repoViews,
                intros.isEmpty() ? null : runUrl(date) + "/mail",
                run.getSubject() != null,
                batchRunnable(date, run.getStatus(), isRunning));
    }

    /**
     * A3: 그날 소개 행으로 지금 다시 조립한 {@code digest}(미리보기 여부는 그날 고정값). 그날 행이나 소개 행이 없으면 빈 값(404).
     * 미리보기 메일 HTML은 컨트롤러가 {@code DailyMailService.composePreview}로 만든다.
     */
    @Transactional(readOnly = true)
    public Optional<DigestView> mailDigest(LocalDate date) {
        return runs.findByRunDate(date).filter(introductions::existsByRun).map(digests::build);
    }

    // ── A4 ────────────────────────────────────────────────────

    /**
     * A4: 그날 그 레포(이름은 대소문자 무시)의 AI 입력 화면. 그날 그 레포의 소개 행이 없으면 빈 값(404).
     * {@code prompt}는 {@code AdminBatchPort.analysisInput}의 결과이고, 비어 있으면(상세 수집 실패) 프롬프트 둘 다 null.
     * 레포 이름은 저장된 이름으로 보여 준다.
     */
    @Transactional(readOnly = true)
    public Optional<AdminAnalysisInputView> inputView(LocalDate date, String fullName, Optional<AdminPrompt> prompt) {
        Optional<DailyRun> run = runs.findByRunDate(date);
        Optional<Repo> repo = repos.findBestByFullNameIgnoreCase(fullName);
        if (run.isEmpty()
                || repo.isEmpty()
                || introductions.findOfRunForRepo(run.get(), repo.get()).isEmpty()) {
            return Optional.empty();
        }
        Repo r = repo.get();
        return Optional.of(new AdminAnalysisInputView(
                date,
                DisplayText.dateLabel(date),
                r.getFullName(),
                runUrl(date) + "#" + DisplayText.anchorId(r.getOwner(), r.getName()),
                prompt.map(AdminPrompt::systemPrompt).orElse(null),
                prompt.map(AdminPrompt::userPrompt).orElse(null)));
    }

    // ── A5 ────────────────────────────────────────────────────

    /** A5: 지금 설정값. 비밀값은 들어 있는지만 담는다. */
    @Transactional(readOnly = true)
    public AdminSettingsView settings() {
        GitjoopProperties.Secrets s = properties.secrets();
        List<AdminSecretView> secrets = List.of(
                new AdminSecretView("GITHUB_TOKEN", present(s.githubToken())),
                new AdminSecretView("ANTHROPIC_API_KEY", present(s.anthropicApiKey())),
                new AdminSecretView("RESEND_API_KEY", present(s.resendApiKey())),
                new AdminSecretView("RESEND_WEBHOOK_SECRET", present(s.resendWebhookSecret())),
                new AdminSecretView("DISCORD_WEBHOOK_URL", present(s.discordWebhookUrl())));
        return new AdminSettingsView(
                runEnvironment.label(),
                properties.mail().previewMode(),
                properties.llm().model(),
                properties.llm().effort(),
                AdminText.cost(properties.llm().dailyCostLimitUsd()),
                flag("gitjoop.schedule.enabled"),
                flag("gitjoop.analyze.deadline-enabled"),
                properties.publicBaseUrl(),
                properties.mail().operatorAddress(),
                secrets);
    }

    // ── 배치 실행 확인 ─────────────────────────────────────────

    /** 배치 실행 POST에 확인이 필요한지: 실행 환경이 운영이고 미리보기 모드가 꺼졌을 때만 (F-037). */
    @Transactional(readOnly = true)
    public boolean batchNeedsConfirmation() {
        return runEnvironment == RunEnvironment.PRODUCTION && !properties.mail().previewMode();
    }

    /** 배치 실행 확인 화면. */
    @Transactional(readOnly = true)
    public AdminConfirmView confirm(LocalDate date) {
        return new AdminConfirmView(date, DisplayText.dateLabel(date), date.toString(), ADMIN + "/batch", runUrl(date));
    }

    // ── 내부 ──────────────────────────────────────────────────

    /** 날 목록을 A1 행으로. 표마다 SQL 문 1개(수집 기록, 소개 행 집계, 발송 행 집계, 알림 기록). */
    private List<AdminRunRowView> rows(List<DailyRun> days, Set<LocalDate> running) {
        if (days.isEmpty()) {
            return List.of();
        }
        List<Long> ids = days.stream().map(DailyRun::getId).toList();
        Map<Long, TrendingSnapshot> snapshotByRun = snapshots.findByRunIdIn(ids).stream()
                .collect(Collectors.toMap(s -> s.getRun().getId(), Function.identity(), (a, b) -> a));
        Map<Long, List<IntroCount>> introsByRun =
                introductions.countByRunIds(ids).stream().collect(Collectors.groupingBy(IntroCount::runId));
        Map<Long, List<DeliveryCount>> deliveriesByRun =
                deliveries.countByRunIds(ids).stream().collect(Collectors.groupingBy(DeliveryCount::runId));
        Map<Long, List<String>> alertsByRun = new HashMap<>();
        for (RunAlert a : alerts.findByIdRunIdInOrderByAlertedAtAscIdAlertKeyAsc(ids)) {
            alertsByRun
                    .computeIfAbsent(a.getId().runId(), k -> new ArrayList<>())
                    .add(AdminText.alert(a.getId().alertKey(), a.getAlertedAt()));
        }
        return days.stream()
                .map(r -> row(
                        r,
                        running.contains(r.getRunDate()),
                        snapshotByRun.get(r.getId()),
                        introsByRun.getOrDefault(r.getId(), List.of()),
                        deliveriesByRun.getOrDefault(r.getId(), List.of()),
                        alertsByRun.getOrDefault(r.getId(), List.of())))
                .toList();
    }

    private static AdminRunRowView row(
            DailyRun run,
            boolean running,
            TrendingSnapshot snapshot,
            List<IntroCount> introCounts,
            List<DeliveryCount> deliveryCounts,
            List<String> alertTexts) {
        long full = 0;
        long shortCount = 0;
        BigDecimal cost = null;
        Map<ShortReason, Long> reasons = new EnumMap<>(ShortReason.class);
        for (IntroCount c : introCounts) {
            if (c.effectiveVolume() == IntroVolume.FULL) {
                full += c.count();
            } else {
                shortCount += c.count();
                if (c.shortReason() != null) {
                    reasons.merge(c.shortReason(), c.count(), Long::sum);
                }
            }
            if (c.costUsd() != null) {
                cost = cost == null ? c.costUsd() : cost.add(c.costUsd());
            }
        }
        LocalDate date = run.getRunDate();
        return new AdminRunRowView(
                date,
                DisplayText.dateLabel(date),
                runUrl(date),
                run.getStatus().name(),
                AdminText.statusLabel(run.getStatus(), run.isSendInterrupted()),
                running,
                AdminText.collectSummary(snapshot),
                Math.toIntExact(full),
                Math.toIntExact(shortCount),
                AdminText.shortReasons(reasons),
                AdminText.dayCost(cost),
                AdminText.sendSummary(deliveryCounts, run.getStatus(), run.isSendInterrupted()),
                Boolean.TRUE.equals(run.getPreview()),
                List.copyOf(alertTexts));
    }

    private static AdminRepoView repoView(
            LocalDate date, Introduction i, RepoDetailSnapshot detail, boolean statusAllowsReanalyze) {
        Repo repo = i.getRepo();
        IntroVolume volume = i.effectiveVolume();
        ShortReason reason = volume == IntroVolume.SHORT ? i.getShortReason() : null;
        String reasonDetail = reason == null
                ? null
                : switch (reason) {
                    case DETAIL_FAILED -> detail == null ? null : detail.getFailureReason();
                    case AI_FAILED -> i.getAiFailureReason();
                    case DEADLINE_PASSED, COST_LIMIT -> null;
                };
        String repoUrl = runUrl(date) + "/repos/" + repo.getOwner() + "/" + repo.getName();
        boolean detailSucceeded = detail != null && detail.isSuccess();
        return new AdminRepoView(
                i.getRank(),
                DisplayText.rankLabel(i.getRank()),
                repo.getFullName(),
                "https://github.com/" + repo.getFullName(),
                DisplayText.anchorId(repo.getOwner(), repo.getName()),
                DisplayText.volumeLabel(volume),
                reason == null ? null : AdminText.shortReasonLabel(reason),
                reasonDetail,
                i.getAnalysisStatus().name(),
                i.getAiRawOutput(),
                i.getAiFailureReason(),
                AdminText.cost(i.getCostUsd()),
                AdminText.analyzedAt(i.getAnalyzedAt()),
                repoUrl + "/input",
                repoUrl + "/reanalyze",
                statusAllowsReanalyze && detailSucceeded);
    }

    /**
     * A2 배치 실행 버튼: 오늘(KST)보다 뒤가 아니고, 지금 돌고 있지 않고, 행이 없거나 {@code SENT}·{@code SENDING}이 아님
     * ({@code COLLECT_FAILED}·{@code MISSED}·{@code SEND_MISSED}·중간 상태는 실행 가능).
     */
    private boolean batchRunnable(LocalDate date, DailyRunStatus status, boolean running) {
        return !date.isAfter(today()) && !running && (status == null || !NOT_RUNNABLE.contains(status));
    }

    private LocalDate today() {
        return LocalDate.ofInstant(clock.instant(), CoreConfiguration.ZONE);
    }

    private boolean flag(String key) {
        return environment.getProperty(key, Boolean.class, true);
    }

    private static boolean present(String secret) {
        return secret != null && !secret.isBlank();
    }

    private static String runUrl(LocalDate date) {
        return ADMIN + "/runs/" + date;
    }
}
