package com.gitjoop.web.archive;

import static com.gitjoop.web.archive.ArchivePages.ARCHIVE_DETAIL;
import static com.gitjoop.web.archive.ArchivePages.ARCHIVE_LIST;
import static com.gitjoop.web.archive.ArchivePages.HOME;
import static com.gitjoop.web.archive.ArchivePages.PRIVACY;
import static com.gitjoop.web.archive.ArchivePages.REPO;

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

/**
 * 첫 화면·아카이브·레포 상세·처리방침 (02-architecture.md §6.2, F-011~F-013, F-029, F-030).
 * 조회 로직은 {@link ArchiveQueryService}(공개된 날만, BE-006)에 있고, 여기서는 결과를 모델에 담기만 한다.
 * 공개되지 않은 날짜·잘못된 날짜 형식·공개된 소개가 없는 레포는 404와 {@code error/404}다.
 */
@Controller
class ArchiveController {

    /** 날짜 경로는 {@code yyyy-MM-dd}(KST)다 (§6.1). ISO 형식은 엄격해서 {@code 2025-1-5}, {@code 2025-02-30}을 거절한다. */
    private static final DateTimeFormatter DATE_PATH = DateTimeFormatter.ISO_LOCAL_DATE;

    private final ArchiveQueryService archive;
    private final ArchivePages pages;
    private final ErrorPages errors;

    ArchiveController(ArchiveQueryService archive, SiteView site) {
        this.archive = archive;
        this.pages = new ArchivePages(site);
        this.errors = new ErrorPages(pages);
    }

    /** W1 첫 화면. 공개된 날이 없으면 {@code digest = null}. {@code errors}는 넣지 않는다 (gitjoop-docs#19). */
    @GetMapping("/")
    ModelAndView home() {
        return new ModelAndView(HOME)
                .addObject("form", SubscribeForm.blank())
                .addObject("digest", archive.latestDigest().orElse(null))
                .addObject("meta", pages.home());
    }

    /** W8 아카이브 목록(최신순). */
    @GetMapping("/archive")
    ModelAndView archiveList() {
        return new ModelAndView(ARCHIVE_LIST)
                .addObject("archive", archive.archive())
                .addObject("meta", pages.archiveList());
    }

    /** W9 아카이브 날짜별 상세. */
    @GetMapping("/archive/{date}")
    ModelAndView archiveDetail(@PathVariable("date") String date) {
        return parseDate(date)
                .flatMap(archive::digest)
                .map(digest -> new ModelAndView(ARCHIVE_DETAIL)
                        .addObject("digest", digest)
                        .addObject("meta", pages.archiveDetail(digest)))
                .orElseGet(errors::notFound);
    }

    /** W10 레포 상세. 이름은 대소문자를 구분하지 않는다(서비스가 처리, §6.3). */
    @GetMapping("/repos/{owner}/{name}")
    ModelAndView repo(@PathVariable("owner") String owner, @PathVariable("name") String name) {
        return archive.repoPage(owner, name)
                .map(repo -> new ModelAndView(REPO)
                        .addObject("repo", repo)
                        .addObject("meta", pages.repo(repo)))
                .orElseGet(errors::notFound);
    }

    /** W11 개인정보 처리방침. 모델은 공통 속성({@code site} 등)뿐이다. */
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
