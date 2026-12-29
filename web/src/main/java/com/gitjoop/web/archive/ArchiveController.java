package com.gitjoop.web.archive;

import static com.gitjoop.web.archive.ArchivePages.ARCHIVE_DETAIL;
import static com.gitjoop.web.archive.ArchivePages.ARCHIVE_LIST;
import static com.gitjoop.web.archive.ArchivePages.HOME;
import static com.gitjoop.web.archive.ArchivePages.PRIVACY;
import static com.gitjoop.web.archive.ArchivePages.REPO;
import static com.gitjoop.web.archive.ArchivePages.REPO_ARCHIVE;

import com.gitjoop.core.archive.ArchiveQueryService;
import com.gitjoop.core.archive.RepoArchiveQuery;
import com.gitjoop.core.log.LogSafe;
import com.gitjoop.core.ops.DailyOpsStats;
import com.gitjoop.core.view.ArchiveListView;
import com.gitjoop.core.view.RepoArchiveView;
import com.gitjoop.core.view.SiteView;
import com.gitjoop.core.view.SubscribeForm;
import java.net.URI;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.Optional;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.util.MultiValueMap;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.ModelAndView;

@Controller
class ArchiveController {

    private static final Logger log = LoggerFactory.getLogger(ArchiveController.class);
    private static final DateTimeFormatter DATE_PATH = DateTimeFormatter.ISO_LOCAL_DATE;

    private final ArchiveQueryService archive;
    private final RepoArchiveQuery repoArchive;
    private final DailyOpsStats opsStats;
    private final ArchivePages pages;
    private final ErrorPages errors;

    ArchiveController(
            ArchiveQueryService archive, RepoArchiveQuery repoArchive, DailyOpsStats opsStats, SiteView site) {
        this.archive = archive;
        this.repoArchive = repoArchive;
        this.opsStats = opsStats;
        this.pages = new ArchivePages(site);
        this.errors = new ErrorPages(pages);
    }

    @GetMapping("/")
    ModelAndView home() {
        return new ModelAndView(HOME)
                .addObject("form", SubscribeForm.blank())
                .addObject("latest", archive.home().orElse(null))
                .addObject("meta", pages.home());
    }

    @GetMapping("/archive")
    ModelAndView repoArchive(
            @RequestParam(name = "q", required = false) @Nullable String q,
            @RequestParam(name = "cat", required = false) @Nullable String cat,
            @RequestParam(name = "lang", required = false) @Nullable String lang,
            @RequestParam(name = "sort", required = false) @Nullable String sort,
            @RequestParam(name = "page", required = false) @Nullable String page) {
        RepoArchiveView view = repoArchive.archive(q, cat, lang, sort, page);
        return new ModelAndView(REPO_ARCHIVE).addObject("repoArchive", view).addObject("meta", pages.repoArchive(view));
    }

    @GetMapping(path = "/archive", params = "find=1")
    ResponseEntity<Void> countEmptySearch(
            @RequestParam(name = "q", required = false) @Nullable String q,
            @RequestParam(name = "cat", required = false) @Nullable String cat,
            @RequestParam(name = "lang", required = false) @Nullable String lang,
            @RequestParam(name = "sort", required = false) @Nullable String sort,
            @RequestParam(name = "page", required = false) @Nullable String page) {
        try {
            if (repoArchive.nothingFound(q)) {
                opsStats.emptySearchFound();
            }
        } catch (RuntimeException e) {
            log.warn("결과 없는 검색을 세지 못함: {}", LogSafe.describe(e));
        }
        return ResponseEntity.status(HttpStatus.SEE_OTHER)
                .cacheControl(CacheControl.noStore())
                .location(URI.create(RepoArchiveQuery.address(q, cat, lang, sort, page)))
                .build();
    }

    @GetMapping("/archive/dates")
    ModelAndView archiveList(@RequestParam MultiValueMap<String, String> params) {
        String month = params.getFirst("month");
        ArchiveListView view = archive.archive(month);
        return new ModelAndView(ARCHIVE_LIST)
                .addObject("archive", view)
                .addObject("meta", pages.archiveList(view, month));
    }

    @GetMapping("/archive/{date}")
    ModelAndView archiveDetail(@PathVariable("date") String date) {
        return parseDate(date)
                .flatMap(archive::digest)
                .map(digest -> new ModelAndView(ARCHIVE_DETAIL)
                        .addObject("digest", digest)
                        .addObject("meta", pages.archiveDetail(digest)))
                .orElseGet(errors::notFound);
    }

    @GetMapping("/repos/{owner}/{name}")
    ModelAndView repo(
            @PathVariable("owner") String owner,
            @PathVariable("name") String name,
            @RequestParam(name = "date", required = false) @Nullable String date) {
        LocalDate day = date == null ? null : parseDate(date).orElse(null);
        return archive.repoPage(owner, name, day)
                .map(repo -> new ModelAndView(REPO)
                        .addObject("repo", repo)
                        .addObject("meta", pages.repo(repo, date != null)))
                .orElseGet(errors::notFound);
    }

    @GetMapping("/privacy")
    ModelAndView privacy() {
        return new ModelAndView(PRIVACY).addObject("meta", pages.privacy());
    }

    private static Optional<LocalDate> parseDate(String value) {
        try {
            return Optional.of(LocalDate.parse(value, DATE_PATH));
        } catch (DateTimeParseException e) {
            return Optional.empty();
        }
    }
}
