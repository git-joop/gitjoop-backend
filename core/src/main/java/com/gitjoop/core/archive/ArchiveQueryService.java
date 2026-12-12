package com.gitjoop.core.archive;

import com.gitjoop.core.config.CoreConfiguration;
import com.gitjoop.core.digest.DigestAssembler;
import com.gitjoop.core.digest.DigestLoader;
import com.gitjoop.core.digest.DigestRow;
import com.gitjoop.core.digest.DigestService;
import com.gitjoop.core.format.DisplayText;
import com.gitjoop.core.intro.IntroVolume;
import com.gitjoop.core.intro.Introduction;
import com.gitjoop.core.intro.IntroductionRepository;
import com.gitjoop.core.repo.Repo;
import com.gitjoop.core.repo.RepoRepository;
import com.gitjoop.core.run.DailyRunRepository;
import com.gitjoop.core.trending.TrendingEntryRepository;
import com.gitjoop.core.view.ArchiveItemView;
import com.gitjoop.core.view.ArchiveListView;
import com.gitjoop.core.view.CardKind;
import com.gitjoop.core.view.DigestView;
import com.gitjoop.core.view.IntroHistoryView;
import com.gitjoop.core.view.RepoCardView;
import com.gitjoop.core.view.RepoPageView;
import java.time.Clock;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ArchiveQueryService {

    private final DigestService digests;
    private final DigestLoader loader;
    private final DigestAssembler assembler;
    private final DailyRunRepository runs;
    private final RepoRepository repos;
    private final IntroductionRepository introductions;
    private final TrendingEntryRepository entries;
    private final Clock clock;

    public ArchiveQueryService(
            DigestService digests,
            DigestLoader loader,
            DigestAssembler assembler,
            DailyRunRepository runs,
            RepoRepository repos,
            IntroductionRepository introductions,
            TrendingEntryRepository entries,
            Clock clock) {
        this.runs = runs;
        this.repos = repos;
        this.introductions = introductions;
        this.entries = entries;
        this.digests = digests;
        this.loader = loader;
        this.assembler = assembler;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public Optional<DigestView> latestDigest() {
        return runs.findLatestPublic().map(digests::build);
    }

    @Transactional(readOnly = true)
    public Optional<DigestView> digest(LocalDate date) {
        return runs.findPublicByRunDate(date).map(digests::build);
    }

    @Transactional(readOnly = true)
    public ArchiveListView archive() {
        List<ArchiveItemView> items = introductions.findPublicDaySummaries().stream()
                .map(s -> new ArchiveItemView(
                        s.runDate(),
                        DisplayText.dateLabel(s.runDate()),
                        "/archive/" + s.runDate(),
                        DigestAssembler.preheader(
                                s.firstEffectiveVolume(), s.firstHook(), s.firstFullName(), s.trendingFirstFullName()),
                        Math.toIntExact(s.introCount())))
                .toList();
        return new ArchiveListView(items, RepoArchiveQuery.ARCHIVE_URL);
    }

    @Transactional(readOnly = true)
    public Optional<RepoPageView> repoPage(String owner, String name) {
        String fullName = owner + "/" + name;
        Optional<Repo> found = repos.findBestByFullNameIgnoreCase(fullName);
        if (found.isEmpty()) {
            return Optional.empty();
        }
        Repo repo = found.get();
        List<Introduction> intros = introductions.findPublicByRepo(repo);
        if (intros.isEmpty()) {
            return Optional.empty();
        }

        String anchorId = DisplayText.anchorId(repo.getOwner(), repo.getName());
        List<IntroHistoryView> history = intros.stream()
                .map(i -> {
                    LocalDate date = i.getRun().getRunDate();
                    return new IntroHistoryView(
                            date,
                            DisplayText.shortDateLabel(date),
                            DisplayText.rankLabel(i.getRank()),
                            DisplayText.volumeLabel(i.effectiveVolume()),
                            "/archive/" + date + "#" + anchorId);
                })
                .toList();

        String totalStars = entries.findLatestPublicTotalStars(repo)
                .map(DisplayText::totalStars)
                .orElse(null);
        String ageLabel = DisplayText.ageLabel(
                repo.getGithubCreatedAt(), LocalDate.ofInstant(clock.instant(), CoreConfiguration.ZONE));

        RepoCardView latestIntro = null;
        String latestIntroDateLabel = null;
        Optional<Introduction> latestFull = intros.stream()
                .filter(i -> i.effectiveVolume() == IntroVolume.FULL)
                .findFirst();
        if (latestFull.isPresent()) {
            LocalDate date = latestFull.get().getRun().getRunDate();
            DigestRow row = rowOf(latestFull.get(), repo);
            if (row != null) {
                latestIntro = assembler.card(row, date, CardKind.FULL);
                latestIntroDateLabel = DisplayText.shortDateLabel(date);
            }
        }

        return Optional.of(new RepoPageView(
                repo.getFullName(),
                "https://github.com/" + repo.getFullName(),
                totalStars,
                ageLabel,
                latestIntro,
                latestIntroDateLabel,
                history));
    }

    private @Nullable DigestRow rowOf(Introduction intro, Repo repo) {
        return loader.load(intro.getRun(), repo).stream().findFirst().orElse(null);
    }
}
