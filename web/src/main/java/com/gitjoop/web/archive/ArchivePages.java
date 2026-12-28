package com.gitjoop.web.archive;

import com.gitjoop.core.view.ArchiveListView;
import com.gitjoop.core.view.DigestView;
import com.gitjoop.core.view.PageMeta;
import com.gitjoop.core.view.RepoArchiveView;
import com.gitjoop.core.view.RepoPageView;
import com.gitjoop.core.view.SiteView;
import com.gitjoop.web.common.CommonModelAttributes;
import org.jspecify.annotations.Nullable;

class ArchivePages {

    static final String HOME = "pages/home";
    static final String REPO_ARCHIVE = "pages/repo-archive";
    static final String ARCHIVE_LIST = "pages/archive-list";
    static final String ARCHIVE_DETAIL = "pages/archive-detail";
    static final String REPO = "pages/repo";
    static final String PRIVACY = "pages/privacy";
    static final String NOT_FOUND = "error/404";
    static final String SERVER_ERROR = "error/500";

    static final String NOT_FOUND_TITLE = "주울 게 없는 곳이에요";
    static final String SERVER_ERROR_TITLE = "잠시 문제가 생겼어요";

    private final SiteView site;
    private final PageMeta defaults;

    ArchivePages(SiteView site) {
        this.site = site;
        this.defaults = CommonModelAttributes.defaultMeta(site);
    }

    PageMeta home() {
        return defaults;
    }

    PageMeta repoArchive(RepoArchiveView view) {
        return new PageMeta(
                "저장소 아카이브 · " + site.name(),
                defaults.description(),
                !view.query().isEmpty());
    }

    PageMeta archiveList(ArchiveListView view, @Nullable String month) {
        String selected = view.selectedMonth();
        boolean unknownMonth = month != null && !month.isEmpty() && selected == null;
        return new PageMeta(
                (selected == null ? "" : selected + " ") + "날짜별 소개 · " + site.name(),
                defaults.description(),
                unknownMonth);
    }

    PageMeta archiveDetail(DigestView digest) {
        return new PageMeta(digest.dateLabel() + " · " + site.name(), orDefault(digest.preheader()), false);
    }

    PageMeta repo(RepoPageView repo, boolean dated) {
        return new PageMeta(repo.fullName() + " · " + site.name(), orDefault(repo.summary()), dated);
    }

    PageMeta privacy() {
        return titled("개인정보 처리방침");
    }

    PageMeta notFound() {
        return titled(NOT_FOUND_TITLE);
    }

    PageMeta serverError() {
        return titled(SERVER_ERROR_TITLE);
    }

    private PageMeta titled(String screenTitle) {
        return new PageMeta(screenTitle + " · " + site.name(), defaults.description(), false);
    }

    private String orDefault(@Nullable String description) {
        return description == null || description.isBlank() ? defaults.description() : description;
    }
}
