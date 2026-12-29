package com.gitjoop.core.archive;

import com.gitjoop.core.archive.SitemapRepository.SitemapRepo;
import com.gitjoop.core.run.DailyRunRepository;
import com.gitjoop.core.view.SiteView;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class SitemapQuery {

    private static final Comparator<SitemapRepo> RECENT_THEN_NAME = Comparator.comparing(SitemapRepo::getLastDate)
            .reversed()
            .thenComparing(SitemapRepo::getFullName, RepoArchiveQuery.NAME_ORDER);

    private final DailyRunRepository runs;
    private final SitemapRepository repository;
    private final String baseUrl;

    public SitemapQuery(DailyRunRepository runs, SitemapRepository repository, SiteView site) {
        this.runs = runs;
        this.repository = repository;
        this.baseUrl = site.baseUrl();
    }

    @Transactional(readOnly = true)
    public List<SitemapUrl> urls() {
        List<LocalDate> dates = runs.findPublicDatesNewestFirst();
        List<SitemapRepo> repos =
                repository.findArchiveRepos().stream().sorted(RECENT_THEN_NAME).toList();
        LocalDate lastIntro = repos.isEmpty() ? null : repos.getFirst().getLastDate();
        LocalDate lastPublic = dates.isEmpty() ? null : dates.getFirst();

        List<SitemapUrl> urls = new ArrayList<>();
        urls.add(new SitemapUrl(baseUrl + "/", lastIntro));
        urls.add(new SitemapUrl(baseUrl + RepoArchiveQuery.ARCHIVE_URL, lastIntro));
        urls.add(new SitemapUrl(baseUrl + RepoArchiveQuery.DATES_URL, lastPublic));
        dates.forEach(date -> urls.add(new SitemapUrl(baseUrl + "/archive/" + date, date)));
        repos.forEach(repo -> urls.add(new SitemapUrl(baseUrl + "/repos/" + repo.getFullName(), repo.getLastDate())));
        return urls;
    }
}
