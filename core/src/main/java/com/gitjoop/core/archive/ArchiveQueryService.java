package com.gitjoop.core.archive;

import com.gitjoop.core.digest.DigestAssembler;
import com.gitjoop.core.digest.DigestService;
import com.gitjoop.core.format.DisplayText;
import com.gitjoop.core.intro.IntroductionRepository;
import com.gitjoop.core.run.DailyRunRepository;
import com.gitjoop.core.view.ArchiveItemView;
import com.gitjoop.core.view.ArchiveListView;
import com.gitjoop.core.view.DigestView;
import com.gitjoop.core.view.HomePreviewView;
import com.gitjoop.core.view.RepoPageView;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ArchiveQueryService {

    private final DigestService digests;
    private final DailyRunRepository runs;
    private final IntroductionRepository introductions;
    private final RepoPageQuery repoPages;
    private final HomePreviewQuery homePreviews;

    public ArchiveQueryService(
            DigestService digests,
            DailyRunRepository runs,
            IntroductionRepository introductions,
            RepoPageQuery repoPages,
            HomePreviewQuery homePreviews) {
        this.runs = runs;
        this.introductions = introductions;
        this.digests = digests;
        this.repoPages = repoPages;
        this.homePreviews = homePreviews;
    }

    public Optional<HomePreviewView> home() {
        return homePreviews.home();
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
                                s.introCount(),
                                s.topNewEffectiveVolume(),
                                s.topNewHook(),
                                s.topNewFullName(),
                                s.trendingFirstFullName()),
                        DisplayText.archiveCountLabel(Math.toIntExact(s.newCount()))))
                .toList();
        return new ArchiveListView(items, RepoArchiveQuery.ARCHIVE_URL);
    }

    public Optional<RepoPageView> repoPage(String owner, String name) {
        return repoPages.repoPage(owner, name);
    }
}
