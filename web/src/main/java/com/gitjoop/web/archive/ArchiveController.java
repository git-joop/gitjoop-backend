package com.gitjoop.web.archive;

import static com.gitjoop.web.archive.ArchivePages.ARCHIVE_DETAIL;
import static com.gitjoop.web.archive.ArchivePages.ARCHIVE_LIST;
import static com.gitjoop.web.archive.ArchivePages.HOME;
import static com.gitjoop.web.archive.ArchivePages.PRIVACY;
import static com.gitjoop.web.archive.ArchivePages.REPO;

import com.gitjoop.core.view.DigestView;
import com.gitjoop.core.view.HomePreviewView;
import com.gitjoop.core.view.SiteView;
import com.gitjoop.core.view.SubscribeForm;
import com.gitjoop.core.view.archive.ArchiveQueryService;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.Optional;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.servlet.ModelAndView;

@Controller
class ArchiveController {

    private static final DateTimeFormatter DATE_PATH = DateTimeFormatter.ISO_LOCAL_DATE;

    private final ArchiveQueryService archive;
    private final ArchivePages pages;
    private final ErrorPages errors;

    ArchiveController(ArchiveQueryService archive, SiteView site) {
        this.archive = archive;
        this.pages = new ArchivePages(site);
        this.errors = new ErrorPages(pages);
    }

    @GetMapping("/")
    ModelAndView home() {
        Optional<DigestView> latest = archive.latestDigest();
        return new ModelAndView(HOME)
                .addObject("form", SubscribeForm.blank())
                .addObject("digest", latest.orElse(null))
                .addObject("latest", latest.map(HomePreviewView::from).orElse(null))
                .addObject("meta", pages.home());
    }

    @GetMapping("/archive")
    ModelAndView archiveList() {
        return new ModelAndView(ARCHIVE_LIST)
                .addObject("archive", archive.archive())
                .addObject("meta", pages.archiveList());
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
    ModelAndView repo(@PathVariable("owner") String owner, @PathVariable("name") String name) {
        return archive.repoPage(owner, name)
                .map(repo -> new ModelAndView(REPO).addObject("repo", repo).addObject("meta", pages.repo(repo)))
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
