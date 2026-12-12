package com.gitjoop.batch.describe;

import com.gitjoop.batch.analyze.AnalysisUsage;
import com.gitjoop.batch.analyze.LlmClient;
import com.gitjoop.batch.analyze.LlmRequest;
import com.gitjoop.batch.analyze.LlmResponse;
import com.gitjoop.batch.repoinfo.RepoInfoRefresher;
import com.gitjoop.core.config.CoreConfiguration;
import com.gitjoop.core.config.GitjoopProperties;
import com.gitjoop.core.describe.DescriptionCallKind;
import com.gitjoop.core.describe.DescriptionCallStatus;
import com.gitjoop.core.describe.DescriptionKind;
import com.gitjoop.core.describe.RepoDescription;
import com.gitjoop.core.describe.RepoDescriptionCall;
import com.gitjoop.core.describe.RepoDescriptionCallRepository;
import com.gitjoop.core.describe.RepoDescriptionContent;
import com.gitjoop.core.describe.RepoDescriptionRepository;
import com.gitjoop.core.port.RepoDescriptionRegenerateResult;
import com.gitjoop.core.repo.Repo;
import com.gitjoop.core.repo.RepoDetailSnapshot;
import com.gitjoop.core.repo.RepoDetailSnapshotRepository;
import com.gitjoop.core.repo.RepoRepository;
import com.gitjoop.core.run.DailyRunRepository;
import java.time.Clock;
import java.time.LocalDate;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CancellationException;
import java.util.concurrent.Executor;
import java.util.concurrent.atomic.AtomicBoolean;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

@Component
public class DescribeJob {

    private static final Logger log = LoggerFactory.getLogger(DescribeJob.class);

    private final LlmClient llm;
    private final RepoInfoRefresher repoInfo;
    private final RepoRepository repos;
    private final DailyRunRepository runs;
    private final RepoDetailSnapshotRepository snapshots;
    private final RepoDescriptionRepository descriptions;
    private final RepoDescriptionCallRepository calls;
    private final GitjoopProperties properties;
    private final DescribePrompt prompt;
    private final TransactionTemplate tx;
    private final Clock clock;
    private final AtomicBoolean running = new AtomicBoolean();

    public DescribeJob(
            LlmClient llm,
            RepoInfoRefresher repoInfo,
            RepoRepository repos,
            DailyRunRepository runs,
            RepoDetailSnapshotRepository snapshots,
            RepoDescriptionRepository descriptions,
            RepoDescriptionCallRepository calls,
            GitjoopProperties properties,
            PlatformTransactionManager transactionManager,
            Clock clock) {
        this.llm = llm;
        this.repoInfo = repoInfo;
        this.repos = repos;
        this.runs = runs;
        this.snapshots = snapshots;
        this.descriptions = descriptions;
        this.calls = calls;
        this.properties = properties;
        this.prompt = new DescribePrompt(properties.llm().maxInputChars());
        this.tx = new TransactionTemplate(transactionManager);
        this.clock = clock;
    }

    public enum Outcome {
        DONE,
        FAILED,
        COST_LIMIT
    }

    public record Summary(int created, int rewritten, int judged, int failed, int skippedCost) {}

    public boolean enabled() {
        return properties.describe().since() != null;
    }

    public Optional<Summary> run() {
        if (!enabled()) {
            log.info("gitjoop.describe.since가 비어 레포 설명 작업을 하지 않습니다");
            return Optional.empty();
        }
        if (!running.compareAndSet(false, true)) {
            log.info("레포 설명 작업이 이미 돌고 있어 건너뜁니다");
            return Optional.empty();
        }
        try {
            return Optional.of(runLocked());
        } finally {
            running.set(false);
        }
    }

    public boolean startIn(Executor executor) {
        if (!running.compareAndSet(false, true)) {
            return false;
        }
        try {
            executor.execute(() -> {
                try {
                    runLocked();
                } catch (CancellationException e) {
                    log.info("레포 설명 작업 중단(인터럽트)");
                } catch (RuntimeException e) {
                    log.error("레포 설명 작업 실패", e);
                } finally {
                    running.set(false);
                }
            });
            return true;
        } catch (RuntimeException e) {
            running.set(false);
            throw e;
        }
    }

    public boolean isRunning() {
        return running.get();
    }

    public RepoDescriptionRegenerateResult regenerate(String fullName) {
        if (!enabled()) {
            return RepoDescriptionRegenerateResult.DISABLED;
        }
        if (!running.compareAndSet(false, true)) {
            return RepoDescriptionRegenerateResult.ALREADY_RUNNING;
        }
        try {
            LocalDate today = today();
            Optional<Long> repoId = Objects.requireNonNull(
                    tx.execute(status -> repos.findByFullName(fullName).map(Repo::getId)));
            if (repoId.isEmpty()) {
                return RepoDescriptionRegenerateResult.NOT_FOUND;
            }
            Day day = new Day(today);
            if (day.overLimit()) {
                return RepoDescriptionRegenerateResult.COST_LIMIT;
            }
            Optional<Source> source = latestSource(repoId.get(), today);
            if (source.isEmpty()) {
                return RepoDescriptionRegenerateResult.NO_DETAIL;
            }
            Outcome outcome = describe(day, repoId.get(), source.get(), DescriptionCallKind.ADMIN, null);
            return switch (outcome) {
                case DONE -> RepoDescriptionRegenerateResult.DONE;
                case FAILED -> RepoDescriptionRegenerateResult.AI_FAILED;
                case COST_LIMIT -> RepoDescriptionRegenerateResult.COST_LIMIT;
            };
        } finally {
            running.set(false);
        }
    }

    private LocalDate today() {
        return LocalDate.ofInstant(clock.instant(), CoreConfiguration.ZONE);
    }

    private Summary runLocked() {
        LocalDate since = properties.describe().since();
        if (since == null) {
            return new Summary(0, 0, 0, 0, 0);
        }
        LocalDate today = today();
        try {
            repoInfo.refreshUnfetched();
        } catch (CancellationException e) {
            throw e;
        } catch (RuntimeException e) {
            log.warn("새 아카이브 레포의 첫 정보 받기 실패", e);
        }
        Day day = new Day(today);
        Set<Long> handled = new HashSet<>();
        for (long repoId : Objects.requireNonNull(tx.execute(status -> descriptions.findRepoIdsToCreate(since)))) {
            if (take(handled, repoId, today)) {
                latestSource(repoId, today)
                        .ifPresentOrElse(
                                source -> describe(day, repoId, source, DescriptionCallKind.NEW, null),
                                () -> log.info("레포 {}는 README가 있는 성공한 상세 수집이 없어 레포 설명을 건너뜁니다", repoId));
            }
        }
        for (long repoId : Objects.requireNonNull(tx.execute(status -> descriptions.findRepoIdsToJudge(today)))) {
            if (take(handled, repoId, today)) {
                todaySource(repoId, today).ifPresent(source -> checkReadme(day, repoId, source));
            }
        }
        for (long repoId : Objects.requireNonNull(tx.execute(status -> descriptions.findRepoIdsToRetry(today)))) {
            if (take(handled, repoId, today)) {
                retry(day, repoId, today);
            }
        }
        Summary summary = day.summary();
        log.info(
                "레포 설명 작업 끝: 새로 씀 {}개, 고쳐 씀 {}개, 판단 {}번, 실패 {}번, 한도로 미룸 {}번",
                summary.created(),
                summary.rewritten(),
                summary.judged(),
                summary.failed(),
                summary.skippedCost());
        return summary;
    }

    private boolean take(Set<Long> handled, long repoId, LocalDate today) {
        if (Thread.currentThread().isInterrupted()) {
            throw new CancellationException("레포 설명 작업이 인터럽트되어 중단됨");
        }
        if (!handled.add(repoId)) {
            return false;
        }
        return !Boolean.TRUE.equals(tx.execute(status -> calls.existsByRepoIdAndCallDate(repoId, today)));
    }

    private void retry(Day day, long repoId, LocalDate today) {
        Optional<Source> source = latestSource(repoId, today);
        if (source.isEmpty()) {
            return;
        }
        Optional<RepoDescriptionCall> last = Objects.requireNonNull(tx.execute(
                status -> calls.findFirstByRepoIdAndKindNotOrderByIdDesc(repoId, DescriptionCallKind.ADMIN)));
        Optional<RepoDescriptionContent> current = currentContent(repoId);
        if (current.isEmpty()) {
            describe(day, repoId, source.get(), DescriptionCallKind.NEW, null);
            return;
        }
        DescriptionCallKind kind = last.map(RepoDescriptionCall::getKind).orElse(DescriptionCallKind.JUDGE);
        if (kind == DescriptionCallKind.REWRITE) {
            String diff =
                    ReadmeChangeJudge.diff(baseReadme(repoId), source.get().readme());
            describe(day, repoId, source.get(), DescriptionCallKind.REWRITE, diff);
        } else if (kind == DescriptionCallKind.JUDGE) {
            checkReadme(day, repoId, source.get());
        }
    }

    private void checkReadme(Day day, long repoId, Source source) {
        CurrentState state = Objects.requireNonNull(tx.execute(status -> {
            RepoDescription current = descriptions.findCurrent(repoId).orElseThrow();
            String base = snapshots
                    .findById(current.getSourceSnapshotId())
                    .map(RepoDetailSnapshot::getReadme)
                    .orElse("");
            return new CurrentState(
                    Objects.requireNonNull(current.getId()),
                    current.content(),
                    Objects.requireNonNullElse(base, ""),
                    current.getNoImpactReadmeHash());
        }));
        ReadmeChangeJudge.Decision decision = ReadmeChangeJudge.decide(
                state.baseReadme(),
                source.readme(),
                state.noImpactHash(),
                properties.llm().maxInputChars());
        switch (decision.action()) {
            case UNCHANGED, ALREADY_SEEN -> log.debug("레포 {} README 변화 없음({})", repoId, decision.action());
            case REWRITE ->
                describe(day, repoId, source, DescriptionCallKind.REWRITE, Objects.requireNonNull(decision.diff()));
            case JUDGE -> judge(day, repoId, source, state, decision);
        }
    }

    private void judge(Day day, long repoId, Source source, CurrentState state, ReadmeChangeJudge.Decision decision) {
        String diff = Objects.requireNonNull(decision.diff());
        if (day.overLimit()) {
            day.skipped(repoId, DescriptionCallKind.JUDGE, source.snapshotId());
            return;
        }
        LlmRequest request = prompt.judge(source.fullName(), diff, state.content());
        LlmResponse response = call(day, repoId, DescriptionCallKind.JUDGE, source.snapshotId(), request);
        if (response == null) {
            return;
        }
        AnalysisUsage usage = AnalysisUsage.of(response, properties.llm());
        String stopFailure = stopFailure(response);
        DescribeOutput.JudgeRead read = stopFailure == null ? DescribeOutput.readJudgement(response.text()) : null;
        if (read == null || read.judgement() == null) {
            String reason = stopFailure != null
                    ? stopFailure
                    : "응답을 읽을 수 없음: " + Objects.requireNonNull(read).failure();
            day.failed(repoId, DescriptionCallKind.JUDGE, source.snapshotId(), reason, usage);
            return;
        }
        DescribeOutput.Judgement judgement = read.judgement();
        tx.executeWithoutResult(status -> {
            RepoDescriptionCall row =
                    day.newCall(repoId, DescriptionCallKind.JUDGE, DescriptionCallStatus.OK, source.snapshotId());
            day.recordUsage(row, usage);
            row.recordJudgement(judgement.affects(), judgement.reason());
            calls.save(row);
            if (!judgement.affects()) {
                descriptions.findById(state.descriptionId()).ifPresent(d -> d.markNoImpact(decision.readmeHash()));
            }
        });
        day.judged++;
        if (judgement.affects()) {
            describe(day, repoId, source, DescriptionCallKind.REWRITE, diff);
        }
    }

    private Outcome describe(
            Day day, long repoId, Source source, DescriptionCallKind kind, @Nullable String readmeDiff) {
        if (day.overLimit()) {
            day.skipped(repoId, kind, source.snapshotId());
            return Outcome.COST_LIMIT;
        }
        Optional<RepoDescriptionContent> current = currentContent(repoId);
        String diff = readmeDiff;
        if (current.isPresent() && diff == null) {
            diff = ReadmeChangeJudge.diff(baseReadme(repoId), source.readme());
        }
        DescribeInput input = new DescribeInput(
                source.fullName(),
                source.githubDescription(),
                source.topics(),
                source.language(),
                source.licenseName(),
                source.licenseSpdx(),
                source.readme(),
                current.orElse(null),
                current.isPresent() ? diff : null);
        LlmResponse response = call(day, repoId, kind, source.snapshotId(), prompt.describe(input));
        if (response == null) {
            return Outcome.FAILED;
        }
        AnalysisUsage usage = AnalysisUsage.of(response, properties.llm());
        String stopFailure = stopFailure(response);
        DescribeOutput.Read read = stopFailure == null ? DescribeOutput.read(response.text()) : null;
        if (read == null || read.content() == null) {
            String reason = stopFailure != null
                    ? stopFailure
                    : "응답을 읽을 수 없음: " + Objects.requireNonNull(read).failure();
            day.failed(repoId, kind, source.snapshotId(), reason, usage);
            return Outcome.FAILED;
        }
        RepoDescriptionContent content = read.content();
        RepoDescriptionContent saved = kind == DescriptionCallKind.NEW ? withoutChangeNote(content) : content;
        DescriptionKind descriptionKind = switch (kind) {
            case NEW -> DescriptionKind.NEW;
            case ADMIN -> DescriptionKind.ADMIN;
            case REWRITE, JUDGE -> DescriptionKind.REWRITE;
        };
        tx.executeWithoutResult(status -> {
            descriptions.findCurrent(repoId).ifPresent(old -> {
                old.retire();
                descriptions.flush();
            });
            RepoDescription description = descriptions.save(new RepoDescription(
                    repoId, descriptionKind, day.today, saved, source.snapshotId(), clock.instant()));
            RepoDescriptionCall row = day.newCall(repoId, kind, DescriptionCallStatus.OK, source.snapshotId());
            day.recordUsage(row, usage);
            row.setDescriptionId(description.getId());
            calls.save(row);
        });
        if (current.isPresent()) {
            day.rewritten++;
        } else {
            day.created++;
        }
        log.info("레포 설명 {} 성공: {}", kind, source.fullName());
        return Outcome.DONE;
    }

    private static RepoDescriptionContent withoutChangeNote(RepoDescriptionContent c) {
        return new RepoDescriptionContent(c.summary(), c.features(), c.category(), c.what(), c.how(), c.who(), null);
    }

    private @Nullable LlmResponse call(
            Day day, long repoId, DescriptionCallKind kind, long snapshotId, LlmRequest request) {
        try {
            return llm.complete(request);
        } catch (RuntimeException e) {
            if (Thread.currentThread().isInterrupted()) {
                CancellationException cancelled = new CancellationException("레포 설명 작업이 인터럽트되어 중단됨");
                cancelled.initCause(e);
                throw cancelled;
            }
            String message = e.getMessage();
            log.warn("레포 설명 {} AI 호출 실패 (레포 {}): {}", kind, repoId, message);
            day.failed(
                    repoId,
                    kind,
                    snapshotId,
                    "호출 실패: " + (message != null ? message : e.getClass().getSimpleName()),
                    null);
            return null;
        }
    }

    private static @Nullable String stopFailure(LlmResponse response) {
        if (response.stopReason() == LlmResponse.StopReason.REFUSAL
                || response.stopReason() == LlmResponse.StopReason.MAX_TOKENS) {
            return "응답이 " + response.stopReason().name() + "로 끝남";
        }
        return null;
    }

    private Optional<RepoDescriptionContent> currentContent(long repoId) {
        return Objects.requireNonNull(
                tx.execute(status -> descriptions.findCurrent(repoId).map(RepoDescription::content)));
    }

    private String baseReadme(long repoId) {
        return Objects.requireNonNull(tx.execute(status -> descriptions
                .findCurrent(repoId)
                .flatMap(d -> snapshots.findById(d.getSourceSnapshotId()))
                .map(RepoDetailSnapshot::getReadme)
                .orElse("")));
    }

    private Optional<Source> latestSource(long repoId, LocalDate today) {
        return Objects.requireNonNull(tx.execute(status -> snapshots
                .findLatestSuccessWithReadmeBefore(repoId, today.plusDays(1))
                .map(DescribeJob::source)));
    }

    private Optional<Source> todaySource(long repoId, LocalDate today) {
        return Objects.requireNonNull(tx.execute(status -> runs.findByRunDate(today)
                .flatMap(run -> repos.findById(repoId).flatMap(repo -> snapshots.findByRepoAndRun(repo, run)))
                .filter(s -> s.isSuccess() && s.getReadme() != null)
                .map(DescribeJob::source)));
    }

    private static Source source(RepoDetailSnapshot snapshot) {
        Repo repo = snapshot.getRepo();
        return new Source(
                Objects.requireNonNull(snapshot.getId()),
                repo.getFullName(),
                repo.getGithubDescription(),
                repo.getTopics(),
                repo.getLanguage(),
                repo.getLicenseName(),
                repo.getLicenseSpdx(),
                Objects.requireNonNullElse(snapshot.getReadme(), ""));
    }

    private record Source(
            long snapshotId,
            String fullName,
            @Nullable String githubDescription,
            List<String> topics,
            @Nullable String language,
            @Nullable String licenseName,
            @Nullable String licenseSpdx,
            String readme) {}

    private record CurrentState(
            long descriptionId,
            RepoDescriptionContent content,
            String baseReadme,
            @Nullable String noImpactHash) {}

    private final class Day {
        final LocalDate today;
        boolean limitReached;
        int created;
        int rewritten;
        int judged;
        int failed;
        int skippedCost;

        Day(LocalDate today) {
            this.today = today;
        }

        boolean overLimit() {
            if (!limitReached) {
                limitReached = Objects.requireNonNull(tx.execute(status -> calls.dailyAiCost(today)))
                                .compareTo(properties.llm().dailyCostLimitUsd())
                        > 0;
            }
            return limitReached;
        }

        RepoDescriptionCall newCall(
                long repoId, DescriptionCallKind kind, DescriptionCallStatus status, long snapshotId) {
            return new RepoDescriptionCall(repoId, kind, today, status, snapshotId, clock.instant());
        }

        void recordUsage(RepoDescriptionCall row, AnalysisUsage usage) {
            row.recordResponse(
                    properties.llm().model(),
                    usage.inputTokens(),
                    usage.outputTokens(),
                    usage.cost(),
                    usage.rawOutput());
        }

        void skipped(long repoId, DescriptionCallKind kind, long snapshotId) {
            tx.executeWithoutResult(
                    status -> calls.save(newCall(repoId, kind, DescriptionCallStatus.SKIPPED_COST, snapshotId)));
            skippedCost++;
        }

        void failed(
                long repoId, DescriptionCallKind kind, long snapshotId, String reason, @Nullable AnalysisUsage usage) {
            tx.executeWithoutResult(status -> {
                RepoDescriptionCall row = newCall(repoId, kind, DescriptionCallStatus.FAILED, snapshotId);
                if (usage != null) {
                    recordUsage(row, usage);
                }
                row.setFailureReason(reason);
                calls.save(row);
            });
            failed++;
            log.warn("레포 설명 {} 실패 (레포 {}): {}", kind, repoId, reason);
        }

        Summary summary() {
            return new Summary(created, rewritten, judged, failed, skippedCost);
        }
    }
}
