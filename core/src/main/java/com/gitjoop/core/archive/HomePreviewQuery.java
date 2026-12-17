package com.gitjoop.core.archive;

import com.gitjoop.core.config.CoreConfiguration;
import com.gitjoop.core.digest.DigestAssembler;
import com.gitjoop.core.digest.DigestLoader;
import com.gitjoop.core.digest.DigestRow;
import com.gitjoop.core.digest.HomePreviews;
import com.gitjoop.core.digest.HomePreviews.RepoFacts;
import com.gitjoop.core.format.InlineMarks;
import com.gitjoop.core.intro.IntroductionRepository;
import com.gitjoop.core.intro.PublicHook;
import com.gitjoop.core.run.DailyRun;
import com.gitjoop.core.view.HomePreviewView;
import java.time.Clock;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class HomePreviewQuery {

    private final IntroductionRepository introductions;
    private final DigestLoader loader;
    private final DigestAssembler assembler;
    private final Clock clock;

    public HomePreviewQuery(
            IntroductionRepository introductions, DigestLoader loader, DigestAssembler assembler, Clock clock) {
        this.introductions = introductions;
        this.loader = loader;
        this.assembler = assembler;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public Optional<HomePreviewView> home() {
        return introductions.findLatestPublicRunWithNewEntries().map(this::preview);
    }

    private HomePreviewView preview(DailyRun run) {
        LocalDate date = run.getRunDate();
        List<DigestRow> rows = loader.load(run);
        Map<Long, String> recentHooks = recentHooks(rows, date);
        Map<String, RepoFacts> facts = new HashMap<>();
        for (DigestRow row : rows) {
            facts.put(
                    row.fullName(),
                    new RepoFacts(row.language(), row.totalStars(), row.todayStars(), recentHooks.get(row.repoId())));
        }
        return HomePreviews.of(
                assembler.assemble(date, Boolean.TRUE.equals(run.getPreview()), rows, null),
                LocalDate.ofInstant(clock.instant(), CoreConfiguration.ZONE),
                facts);
    }

    private Map<Long, String> recentHooks(List<DigestRow> rows, LocalDate until) {
        Map<Long, String> newest = new HashMap<>();
        for (PublicHook found : introductions.findPublicHooksNewestFirst(
                rows.stream().map(DigestRow::repoId).toList(), until)) {
            String hook = InlineMarks.strip(found.hook());
            if (hook != null) {
                newest.putIfAbsent(found.repoId(), hook);
            }
        }
        return newest;
    }
}
