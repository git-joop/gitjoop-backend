package com.gitjoop.core.archive;

import com.gitjoop.core.digest.DigestAssembler;
import com.gitjoop.core.digest.DigestService;
import com.gitjoop.core.format.DisplayText;
import com.gitjoop.core.intro.IntroductionRepository;
import com.gitjoop.core.intro.PublicDaySummary;
import com.gitjoop.core.run.DailyRunRepository;
import com.gitjoop.core.view.ArchiveItemView;
import com.gitjoop.core.view.ArchiveListView;
import com.gitjoop.core.view.ArchiveMonthLinkView;
import com.gitjoop.core.view.ArchiveMonthView;
import com.gitjoop.core.view.DigestView;
import com.gitjoop.core.view.HomePreviewView;
import com.gitjoop.core.view.RepoPageView;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ArchiveQueryService {

    private static final int FIRST_SCREEN_MONTHS = 2;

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
    public ArchiveListView archive(@Nullable String month) {
        List<LocalDate> dates = runs.findPublicDatesNewestFirst();
        if (dates.isEmpty()) {
            return new ArchiveListView(List.of(), null, null, null, RepoArchiveQuery.ARCHIVE_URL);
        }
        List<YearMonth> publicMonths =
                dates.stream().map(YearMonth::from).distinct().toList();
        Optional<YearMonth> selected =
                publicMonths.stream().filter(m -> m.toString().equals(month)).findFirst();
        int first = selected.map(publicMonths::indexOf).orElse(0);
        int end = selected.isPresent() ? first + 1 : Math.min(FIRST_SCREEN_MONTHS, publicMonths.size());
        LocalDate latest = dates.getFirst();
        List<ArchiveItemView> items = introductions
                .findPublicDaySummaries(
                        publicMonths.get(end - 1).atDay(1),
                        publicMonths.get(first).atEndOfMonth())
                .stream()
                .map(s -> item(s, s.runDate().equals(latest)))
                .toList();
        return new ArchiveListView(
                months(items),
                selected.map(DisplayText::monthLabel).orElse(null),
                end < publicMonths.size() ? monthLink(publicMonths.get(end)) : null,
                first > 0 ? monthLink(publicMonths.get(first - 1)) : null,
                RepoArchiveQuery.ARCHIVE_URL);
    }

    private static ArchiveMonthLinkView monthLink(YearMonth month) {
        return new ArchiveMonthLinkView(DisplayText.monthLabel(month), RepoArchiveQuery.DATES_URL + "?month=" + month);
    }

    private static ArchiveItemView item(PublicDaySummary s, boolean latest) {
        return new ArchiveItemView(
                s.runDate(),
                DisplayText.dateLabel(s.runDate()),
                "/archive/" + s.runDate(),
                DisplayText.dayOfMonthLabel(s.runDate()),
                DisplayText.weekdayLabel(s.runDate()),
                latest,
                DigestAssembler.preheader(
                        s.introCount(),
                        s.topNewEffectiveVolume(),
                        s.topNewHook(),
                        s.topNewFullName(),
                        s.trendingFirstFullName()),
                DisplayText.archiveCountLabel(Math.toIntExact(s.newCount())),
                s.newCount() > 0);
    }

    private static List<ArchiveMonthView> months(List<ArchiveItemView> items) {
        Map<YearMonth, List<ArchiveItemView>> byMonth = items.stream()
                .collect(Collectors.groupingBy(
                        i -> YearMonth.from(i.date()), LinkedHashMap::new, Collectors.toUnmodifiableList()));
        return byMonth.entrySet().stream()
                .map(e -> new ArchiveMonthView(DisplayText.monthLabel(e.getKey()), e.getValue()))
                .toList();
    }

    public Optional<RepoPageView> repoPage(String owner, String name, @Nullable LocalDate date) {
        return repoPages.repoPage(owner, name, date);
    }
}
