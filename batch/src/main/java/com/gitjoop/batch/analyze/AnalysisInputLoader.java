package com.gitjoop.batch.analyze;

import com.gitjoop.batch.detail.ChangelogEntries;
import com.gitjoop.batch.detail.DetailHistory;
import com.gitjoop.core.config.GitjoopProperties;
import com.gitjoop.core.describe.RepoDescription;
import com.gitjoop.core.describe.RepoDescriptionContent;
import com.gitjoop.core.describe.RepoDescriptionRepository;
import com.gitjoop.core.describe.ShownDescription;
import com.gitjoop.core.intro.AnalysisStatus;
import com.gitjoop.core.intro.IntroVolume;
import com.gitjoop.core.intro.Introduction;
import com.gitjoop.core.intro.IntroductionRepository;
import com.gitjoop.core.repo.Release;
import com.gitjoop.core.repo.Repo;
import com.gitjoop.core.repo.RepoDetailDocumentRepository;
import com.gitjoop.core.repo.RepoDetailSnapshot;
import com.gitjoop.core.run.DailyRun;
import com.gitjoop.core.run.DailyRunRepository;
import com.gitjoop.core.trending.TrendingEntry;
import com.gitjoop.core.trending.TrendingEntryRepository;
import java.time.LocalDate;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.stream.Stream;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

@Component
class AnalysisInputLoader {

    private final DailyRunRepository runs;
    private final IntroductionRepository introductions;
    private final TrendingEntryRepository entries;
    private final DetailHistory history;
    private final RepoDescriptionRepository descriptions;
    private final RepoDetailDocumentRepository documents;
    private final TransactionTemplate tx;
    private final AnalysisPrompt prompt;

    AnalysisInputLoader(
            DailyRunRepository runs,
            IntroductionRepository introductions,
            TrendingEntryRepository entries,
            DetailHistory history,
            RepoDescriptionRepository descriptions,
            RepoDetailDocumentRepository documents,
            GitjoopProperties properties,
            PlatformTransactionManager transactionManager) {
        this.runs = runs;
        this.introductions = introductions;
        this.entries = entries;
        this.history = history;
        this.descriptions = descriptions;
        this.documents = documents;
        this.tx = new TransactionTemplate(transactionManager);
        this.prompt = new AnalysisPrompt(properties.llm().maxInputChars());
    }

    DailyRun run(long runId) {
        return Objects.requireNonNull(tx.execute(status -> loadRun(runId)));
    }

    List<AnalysisJob> jobs(long runId) {
        return Objects.requireNonNull(tx.execute(status -> {
            DailyRun run = loadRun(runId);
            return introductions.findOfRunByAnalysisStatus(run, AnalysisStatus.PENDING).stream()
                    .map(intro -> job(run, intro))
                    .flatMap(Optional::stream)
                    .toList();
        }));
    }

    List<Unchanged> unchangedReturns(long runId) {
        return Objects.requireNonNull(tx.execute(status -> {
            DailyRun run = loadRun(runId);
            return introductions.findOfRunByAnalysisStatus(run, AnalysisStatus.PENDING).stream()
                    .filter(intro -> intro.getPlannedVolume() == IntroVolume.RETURN)
                    .filter(intro -> !changes(run, intro).any())
                    .map(intro -> new Unchanged(
                            Objects.requireNonNull(intro.getId()),
                            intro.getRepo().getFullName(),
                            label(intro.getRepo(), run.getRunDate()),
                            oneLiner(intro.getRepo(), run.getRunDate())))
                    .toList();
        }));
    }

    Reanalysis reanalysis(long introId) {
        return Objects.requireNonNull(tx.execute(status -> {
            Optional<Introduction> found = introductions.findById(introId);
            if (found.isEmpty()) {
                return new Reanalysis(Reanalyzer.Availability.NO_DETAIL, null);
            }
            Introduction intro = found.get();
            IntroVolume planned = intro.getPlannedVolume();
            if (planned != IntroVolume.FULL && planned != IntroVolume.RETURN) {
                return new Reanalysis(Reanalyzer.Availability.NOT_ANALYZABLE, null);
            }
            if (history.of(intro.getRepo(), intro.getRun())
                    .filter(RepoDetailSnapshot::isSuccess)
                    .isEmpty()) {
                return new Reanalysis(Reanalyzer.Availability.NO_DETAIL, null);
            }
            return job(intro.getRun(), intro)
                    .map(job -> new Reanalysis(Reanalyzer.Availability.READY, job))
                    .orElseGet(() -> new Reanalysis(Reanalyzer.Availability.NOT_ANALYZABLE, null));
        }));
    }

    private Optional<AnalysisJob> job(DailyRun run, Introduction intro) {
        long introId = Objects.requireNonNull(intro.getId());
        if (intro.getPlannedVolume() == IntroVolume.RETURN) {
            return returnInput(run, intro)
                    .map(input -> new AnalysisJob(
                            introId,
                            input.fullName(),
                            prompt.request(input),
                            AnalysisPrompt.allowedEvidenceIds(input),
                            true,
                            IntroVolume.RETURN,
                            label(intro.getRepo(), run.getRunDate()),
                            oneLiner(intro.getRepo(), run.getRunDate())));
        }
        AnalysisInput input = input(run, intro);
        return Optional.of(
                new AnalysisJob(introId, input.fullName(), prompt.request(input), AnalysisPrompt.hasChanges(input)));
    }

    private DailyRun loadRun(long runId) {
        return runs.findById(runId).orElseThrow(() -> new IllegalArgumentException("daily_run이 없습니다: " + runId));
    }

    AnalysisInput input(DailyRun run, Introduction intro) {
        Repo repo = intro.getRepo();
        Optional<TrendingEntry> entry =
                entries.findOfRunForRepo(run, repo).stream().findFirst();
        Optional<RepoDetailSnapshot> today = history.of(repo, run).filter(RepoDetailSnapshot::isSuccess);
        boolean hasPrevious = history.previous(repo, run.getRunDate()).isPresent();
        List<AnalysisInput.ReleaseNote> releases = history.releasesToPass(repo, run).stream()
                .map(AnalysisInputLoader::note)
                .toList();
        return new AnalysisInput(
                repo.getFullName(),
                run.getRunDate(),
                intro.getRank(),
                intro.getPreviousRank(),
                entry.map(TrendingEntry::getDescription).orElse(null),
                entry.map(TrendingEntry::getLanguage).orElse(null),
                entry.map(TrendingEntry::getTodayStars).orElse(null),
                entry.map(TrendingEntry::getTotalStars).orElse(null),
                repo.getGithubCreatedAt(),
                today.map(RepoDetailSnapshot::getReadme).orElse(null),
                today.map(this::docs).orElse(List.of()),
                hasPrevious,
                hasPrevious ? today.map(RepoDetailSnapshot::getReadmeDiff).orElse(null) : null,
                hasPrevious ? today.map(RepoDetailSnapshot::getChangelogAdded).orElse(null) : null,
                hasPrevious
                        ? List.of()
                        : ChangelogEntries.recent(
                                today.map(RepoDetailSnapshot::getChangelog).orElse(null),
                                run.getRunDate(),
                                AnalysisPrompt.CHANGELOG_MAX_AGE_DAYS),
                releases);
    }

    private List<AnalysisInput.RepoDoc> docs(RepoDetailSnapshot snapshot) {
        return documents.findBySnapshotOrderByPositionAsc(snapshot).stream()
                .map(doc -> new AnalysisInput.RepoDoc(doc.getPath(), doc.getContent()))
                .toList();
    }

    Optional<ReturnInput> returnInput(DailyRun run, Introduction intro) {
        LocalDate lastIntroDate = intro.getLastIntroDate();
        DetailHistory.ReturnChanges changes = changes(run, intro);
        if (lastIntroDate == null || !changes.any()) {
            return Optional.empty();
        }
        Repo repo = intro.getRepo();
        Optional<TrendingEntry> entry =
                entries.findOfRunForRepo(run, repo).stream().findFirst();
        RepoDescriptionContent description = descriptions
                .findCurrent(Objects.requireNonNull(repo.getId()))
                .map(RepoDescription::content)
                .orElse(null);
        return Optional.of(new ReturnInput(
                repo.getFullName(),
                run.getRunDate(),
                intro.getRank(),
                entry.map(TrendingEntry::getTodayStars).orElse(null),
                entry.map(TrendingEntry::getTotalStars).orElse(null),
                lastIntroDate,
                description,
                description != null ? description.summary() : oneLiner(repo, run.getRunDate()),
                changes.readmeDiff(),
                changes.changelogAdded(),
                changes.releases().stream().map(AnalysisInputLoader::note).toList()));
    }

    private DetailHistory.ReturnChanges changes(DailyRun run, Introduction intro) {
        return history.sinceLastIntro(intro.getRepo(), run, intro.getLastIntroDate());
    }

    private @Nullable String oneLiner(Repo repo, LocalDate runDate) {
        return descriptions
                .findShown(Objects.requireNonNull(repo.getId()))
                .map(ShownDescription::summary)
                .or(() -> publicFullIntrosBefore(repo, runDate)
                        .filter(i -> i.getOneLiner() != null)
                        .findFirst()
                        .map(Introduction::getOneLiner))
                .orElse(null);
    }

    private @Nullable String label(Repo repo, LocalDate runDate) {
        return publicFullIntrosBefore(repo, runDate)
                .findFirst()
                .map(Introduction::getLabel)
                .orElse(null);
    }

    private Stream<Introduction> publicFullIntrosBefore(Repo repo, LocalDate runDate) {
        return introductions.findPublicByRepo(repo).stream()
                .filter(i -> i.getRun().getRunDate().isBefore(runDate))
                .filter(i -> i.effectiveVolume() == IntroVolume.FULL);
    }

    private static AnalysisInput.ReleaseNote note(Release r) {
        return new AnalysisInput.ReleaseNote(r.getTag(), r.getName(), r.getPublishedAt(), r.getBody());
    }

    record Unchanged(
            long introId,
            String fullName,
            @Nullable String label,
            @Nullable String oneLiner) {}

    record Reanalysis(
            Reanalyzer.Availability availability, @Nullable AnalysisJob job) {}
}
