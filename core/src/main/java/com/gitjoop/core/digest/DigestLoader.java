package com.gitjoop.core.digest;

import com.gitjoop.core.config.CoreConfiguration;
import com.gitjoop.core.format.DisplayText;
import com.gitjoop.core.intro.IntroVolume;
import com.gitjoop.core.intro.Introduction;
import com.gitjoop.core.intro.IntroductionRepository;
import com.gitjoop.core.repo.ReleaseDate;
import com.gitjoop.core.repo.ReleaseRepository;
import com.gitjoop.core.repo.Repo;
import com.gitjoop.core.run.DailyRun;
import com.gitjoop.core.trending.TrendingEntry;
import com.gitjoop.core.trending.TrendingEntryRepository;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
public class DigestLoader {

    private final IntroductionRepository introductions;
    private final TrendingEntryRepository entries;
    private final ReleaseRepository releases;

    public DigestLoader(
            IntroductionRepository introductions, TrendingEntryRepository entries, ReleaseRepository releases) {
        this.introductions = introductions;
        this.entries = entries;
        this.releases = releases;
    }

    @Transactional(readOnly = true)
    public List<DigestRow> load(DailyRun run) {
        List<Introduction> intros = introductions.findByRunOrderByRankAsc(run);
        return intros.isEmpty() ? List.of() : toRows(intros, entries.findOfRun(run));
    }

    @Transactional(readOnly = true)
    public List<DigestRow> load(DailyRun run, @Nullable Repo onlyRepo) {
        if (onlyRepo == null) {
            return load(run);
        }
        List<Introduction> intros = introductions.findOfRunForRepo(run, onlyRepo);
        return intros.isEmpty() ? List.of() : toRows(intros, entries.findOfRunForRepo(run, onlyRepo));
    }

    private List<DigestRow> toRows(List<Introduction> intros, List<TrendingEntry> runEntries) {
        Map<Long, TrendingEntry> entryByRepo =
                runEntries.stream().collect(Collectors.toMap(e -> e.getRepo().getId(), e -> e, (a, b) -> a));
        Map<Long, Map<String, LocalDate>> releaseDates = releaseDates(intros);

        return intros.stream()
                .map(i -> toRow(
                        i,
                        entryByRepo.get(i.getRepo().getId()),
                        releaseDates.getOrDefault(i.getRepo().getId(), Map.of())))
                .toList();
    }

    private Map<Long, Map<String, LocalDate>> releaseDates(List<Introduction> intros) {
        Set<Long> repoIds = new HashSet<>();
        Set<String> tags = new HashSet<>();
        for (Introduction i : intros) {
            if (hasStoredEvidenceText(i)) {
                continue;
            }
            List<String> needed = DisplayText.releaseTags(i.getEvidenceIds());
            if (!needed.isEmpty()) {
                repoIds.add(i.getRepo().getId());
                tags.addAll(needed);
            }
        }
        if (tags.isEmpty()) {
            return Map.of();
        }
        Map<Long, Map<String, LocalDate>> byRepo = new HashMap<>();
        for (ReleaseDate r : releases.findReleaseDates(repoIds, tags)) {
            byRepo.computeIfAbsent(r.repoId(), k -> new HashMap<>())
                    .put(r.tag(), r.publishedAt().atZone(CoreConfiguration.ZONE).toLocalDate());
        }
        return byRepo;
    }

    private static boolean hasStoredEvidenceText(Introduction i) {
        return i.getEvidenceText() != null && !i.getEvidenceText().isBlank();
    }

    private static DigestRow toRow(Introduction i, @Nullable TrendingEntry entry, Map<String, LocalDate> releaseDates) {
        Repo repo = i.getRepo();
        IntroVolume volume = i.effectiveVolume();
        return new DigestRow(
                Objects.requireNonNull(repo.getId()),
                repo.getOwner(),
                repo.getName(),
                i.getRank(),
                i.getPreviousRank(),
                volume,
                i.getEntryKind(),
                i.getStreakStartDate(),
                i.getReturnCount(),
                i.getLastIntroDate(),
                i.getNewReleaseTag(),
                i.getHook(),
                i.getLabel(),
                i.getOneLiner(),
                i.getEasyExplanation(),
                i.getReason(),
                evidenceText(i, releaseDates),
                i.getDetail(),
                i.getDetailDoc(),
                entry == null ? null : entry.getLanguage(),
                entry == null ? null : entry.getTodayStars(),
                entry == null ? null : entry.getTotalStars(),
                repo.getGithubCreatedAt());
    }

    private static @Nullable String evidenceText(Introduction i, Map<String, LocalDate> releaseDates) {
        if (hasStoredEvidenceText(i)) {
            return i.getEvidenceText();
        }
        if (i.getEvidenceIds() == null) {
            return null;
        }
        return DisplayText.evidenceText(i.getEvidenceIds(), releaseDates);
    }
}
