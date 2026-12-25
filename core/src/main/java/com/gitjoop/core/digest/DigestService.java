package com.gitjoop.core.digest;

import com.gitjoop.core.describe.RepoDescription;
import com.gitjoop.core.describe.RepoDescriptionRepository;
import com.gitjoop.core.intro.IntroVolume;
import com.gitjoop.core.intro.IntroductionRepository;
import com.gitjoop.core.intro.PastIntro;
import com.gitjoop.core.run.DailyRun;
import com.gitjoop.core.trending.TrendingEntryRepository;
import com.gitjoop.core.view.DigestView;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class DigestService {

    private final TrendingEntryRepository entries;
    private final DigestLoader loader;
    private final DigestAssembler assembler;
    private final IntroductionRepository introductions;
    private final RepoDescriptionRepository descriptions;

    public DigestService(
            TrendingEntryRepository entries,
            DigestLoader loader,
            DigestAssembler assembler,
            IntroductionRepository introductions,
            RepoDescriptionRepository descriptions) {
        this.entries = entries;
        this.loader = loader;
        this.assembler = assembler;
        this.introductions = introductions;
        this.descriptions = descriptions;
    }

    @Transactional(readOnly = true)
    public DigestView build(DailyRun run) {
        List<DigestRow> rows = loader.load(run);
        return assembler.assemble(
                run.getRunDate(),
                Boolean.TRUE.equals(run.getPreview()),
                rows,
                trendingFirst(run),
                pasts(rows, run.getRunDate()));
    }

    private Map<Long, RepoPast> pasts(List<DigestRow> rows, LocalDate date) {
        if (rows.isEmpty()) {
            return Map.of();
        }
        Map<Long, RepoPast> pasts = new HashMap<>();
        for (PastIntro intro : introductions.findPublicPastIntrosNewestFirst(
                rows.stream().map(DigestRow::repoId).toList(), date)) {
            RepoPast newer = pasts.get(intro.repoId());
            if (newer != null && newer.fullDate() != null) {
                continue;
            }
            boolean full = intro.volume() == IntroVolume.FULL;
            pasts.put(
                    intro.repoId(),
                    new RepoPast(true, full ? intro.runDate() : null, full ? intro.hook() : null, null));
        }
        addSummaries(rows, pasts);
        return pasts;
    }

    private void addSummaries(List<DigestRow> rows, Map<Long, RepoPast> pasts) {
        List<Long> untitled = rows.stream()
                .filter(row -> !row.newEntry())
                .map(DigestRow::repoId)
                .filter(repoId -> pasts.getOrDefault(repoId, RepoPast.NONE).title() == null)
                .toList();
        if (untitled.isEmpty()) {
            return;
        }
        for (RepoDescription description : descriptions.findCurrentIn(untitled)) {
            pasts.compute(
                    description.getRepoId(),
                    (repoId, past) -> (past == null ? RepoPast.NONE : past).withSummary(description.getSummary()));
        }
    }

    private @Nullable String trendingFirst(DailyRun run) {
        return entries.findFirstRankFullName(run).orElse(null);
    }
}
