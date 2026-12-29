package com.gitjoop.core.admin;

import com.gitjoop.core.config.CoreConfiguration;
import com.gitjoop.core.config.GitjoopProperties;
import com.gitjoop.core.config.RunEnvironment;
import com.gitjoop.core.delivery.DeliveryCount;
import com.gitjoop.core.delivery.DeliveryRepository;
import com.gitjoop.core.describe.DailyAiCost;
import com.gitjoop.core.describe.RepoDescriptionCallRepository;
import com.gitjoop.core.digest.DigestService;
import com.gitjoop.core.format.DisplayText;
import com.gitjoop.core.inquiry.InquiryAdminService;
import com.gitjoop.core.intro.AnalysisStatus;
import com.gitjoop.core.intro.EntryKind;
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
import org.jspecify.annotations.Nullable;
import org.springframework.core.env.Environment;
import org.springframework.data.domain.Limit;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AdminQueryService {

    public static final int RUN_LIST_LIMIT = 60;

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
    private final RepoDescriptionCallRepository calls;
    private final DigestService digests;
    private final InquiryAdminService inquiries;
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
            RepoDescriptionCallRepository calls,
            DigestService digests,
            InquiryAdminService inquiries,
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
        this.calls = calls;
        this.digests = digests;
        this.inquiries = inquiries;
        this.properties = properties;
        this.runEnvironment = runEnvironment;
        this.environment = environment;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public AdminHeaderView header() {
        return new AdminHeaderView(
                runEnvironment,
                runEnvironment.label(),
                runEnvironment == RunEnvironment.PRODUCTION,
                inquiries.uncheckedCount());
    }

    @Transactional(readOnly = true)
    public AdminRunListView runList(Set<LocalDate> running) {
        List<DailyRun> latest = runs.findAllByOrderByRunDateDesc(Limit.of(RUN_LIST_LIMIT));
        return new AdminRunListView(rows(latest, running), today().toString());
    }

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
                    0,
                    0,
                    0,
                    null,
                    AdminText.dayCost(calls.dailyAiCost(date)),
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

    @Transactional(readOnly = true)
    public Optional<DigestView> mailDigest(LocalDate date) {
        return runs.findByRunDate(date).filter(introductions::existsByRun).map(digests::build);
    }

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
                properties.llm().fallbackModel(),
                AdminText.cost(properties.llm().dailyCostLimitUsd()),
                flag("gitjoop.schedule.enabled"),
                flag("gitjoop.analyze.deadline-enabled"),
                properties.publicBaseUrl(),
                properties.mail().operatorAddress(),
                secrets);
    }

    @Transactional(readOnly = true)
    public boolean batchNeedsConfirmation() {
        return runEnvironment == RunEnvironment.PRODUCTION && !properties.mail().previewMode();
    }

    @Transactional(readOnly = true)
    public AdminConfirmView confirm(LocalDate date) {
        return new AdminConfirmView(date, DisplayText.dateLabel(date), date.toString(), ADMIN + "/batch", runUrl(date));
    }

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
        Map<LocalDate, DailyAiCost> costs =
                calls.dailyAiCosts(days.getLast().getRunDate(), days.getFirst().getRunDate());
        return days.stream()
                .map(r -> row(
                        r,
                        running.contains(r.getRunDate()),
                        snapshotByRun.get(r.getId()),
                        introsByRun.getOrDefault(r.getId(), List.of()),
                        costs.getOrDefault(r.getRunDate(), DailyAiCost.ZERO),
                        deliveriesByRun.getOrDefault(r.getId(), List.of()),
                        alertsByRun.getOrDefault(r.getId(), List.of())))
                .toList();
    }

    private static AdminRunRowView row(
            DailyRun run,
            boolean running,
            @Nullable TrendingSnapshot snapshot,
            List<IntroCount> introCounts,
            DailyAiCost cost,
            List<DeliveryCount> deliveryCounts,
            List<String> alertTexts) {
        Map<IntroVolume, Long> newByVolume = new EnumMap<>(IntroVolume.class);
        long newCount = 0;
        long stayCount = 0;
        Map<ShortReason, Long> reasons = new EnumMap<>(ShortReason.class);
        for (IntroCount c : introCounts) {
            IntroVolume volume = c.effectiveVolume();
            if (c.entryKind() == EntryKind.STAYING) {
                stayCount += c.count();
            } else {
                newCount += c.count();
                newByVolume.merge(volume, c.count(), Long::sum);
            }
            if (volume == IntroVolume.SHORT && c.shortReason() != null) {
                reasons.merge(c.shortReason(), c.count(), Long::sum);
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
                Math.toIntExact(newCount),
                count(newByVolume, IntroVolume.FULL),
                count(newByVolume, IntroVolume.RETURN),
                count(newByVolume, IntroVolume.SHORT),
                Math.toIntExact(stayCount),
                AdminText.shortReasons(reasons),
                AdminText.dayCost(cost.total()),
                AdminText.sendSummary(deliveryCounts, run.getStatus(), run.isSendInterrupted()),
                Boolean.TRUE.equals(run.getPreview()),
                List.copyOf(alertTexts));
    }

    private static int count(Map<IntroVolume, Long> counts, IntroVolume volume) {
        return Math.toIntExact(counts.getOrDefault(volume, 0L));
    }

    private static boolean analyzable(Introduction i) {
        return switch (i.getPlannedVolume()) {
            case FULL -> true;
            case RETURN -> i.getAnalysisStatus() != AnalysisStatus.NO_CHANGE;
            case LINE, SHORT -> false;
        };
    }

    private static AdminRepoView repoView(
            LocalDate date, Introduction i, @Nullable RepoDetailSnapshot detail, boolean statusAllowsReanalyze) {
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
                AdminText.kindLabel(i.getEntryKind()),
                AdminText.volumeLabel(volume),
                AdminText.skipLabel(i.getEntryKind(), i.getAnalysisStatus()),
                reason == null ? null : AdminText.shortReasonLabel(reason),
                reasonDetail,
                i.getAnalysisStatus().name(),
                i.getAiRawOutput(),
                i.getAiFailureReason(),
                i.getAiModel(),
                AdminText.refusal(i.getRefusalModel(), i.getRefusalCategory(), i.getRefusalExplanation()),
                AdminText.cost(i.getCostUsd()),
                AdminText.analyzedAt(i.getAnalyzedAt()),
                repoUrl + "/input",
                repoUrl + "/reanalyze",
                statusAllowsReanalyze && detailSucceeded && analyzable(i));
    }

    private boolean batchRunnable(LocalDate date, @Nullable DailyRunStatus status, boolean running) {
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
