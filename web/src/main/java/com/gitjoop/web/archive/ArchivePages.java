package com.gitjoop.web.archive;

import com.gitjoop.core.archive.RepoArchiveQuery;
import com.gitjoop.core.format.DisplayText;
import com.gitjoop.core.view.ArchiveListView;
import com.gitjoop.core.view.DigestView;
import com.gitjoop.core.view.PageLinkView;
import com.gitjoop.core.view.PageMeta;
import com.gitjoop.core.view.PagerView;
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

    private static final String HOME_TITLE_TAIL = " - GitHub 트렌딩을 매일 아침 한국어 메일로";
    private static final String REPO_ARCHIVE_TITLE = "한국어로 읽는 GitHub 저장소 모음";
    private static final String REPO_ARCHIVE_DESCRIPTION =
            "깃줍이 GitHub 탑10에서 주운 저장소를 한국어 설명과 함께 모아 뒀어요. 이름이나 하는 일로 찾아보세요.";
    private static final String ARCHIVE_LIST_TITLE = "날짜별 GitHub 트렌딩 소개";
    private static final String ARCHIVE_LIST_DESCRIPTION = "아침마다 GitHub 탑10에서 주운 저장소를 날짜별로 모아 뒀어요.";

    private final SiteView site;
    private final PageMeta defaults;

    ArchivePages(SiteView site) {
        this.site = site;
        this.defaults = CommonModelAttributes.defaultMeta(site);
    }

    PageMeta home() {
        String title = site.name() + HOME_TITLE_TAIL;
        return new PageMeta(title, title, defaults.description(), false, site.baseUrl() + "/");
    }

    PageMeta repoArchive(RepoArchiveView view) {
        return listed(
                REPO_ARCHIVE_TITLE, REPO_ARCHIVE_DESCRIPTION, !view.query().isEmpty(), repoArchivePath(view));
    }

    PageMeta archiveList(ArchiveListView view, @Nullable String month) {
        String selected = view.selectedMonth();
        boolean unknownMonth = month != null && !month.isEmpty() && selected == null;
        return listed(
                selected == null ? ARCHIVE_LIST_TITLE : selected + " GitHub 트렌딩 소개",
                ARCHIVE_LIST_DESCRIPTION,
                unknownMonth,
                RepoArchiveQuery.DATES_URL + (selected == null ? "" : "?month=" + month));
    }

    PageMeta archiveDetail(DigestView digest) {
        return listed(
                DisplayText.fullDateLabel(digest.date()) + " GitHub 트렌딩",
                orDefault(digest.preheader()),
                false,
                "/archive/" + digest.date());
    }

    PageMeta repo(RepoPageView repo, boolean dated) {
        String headline = repo.headline();
        return listed(
                headline == null ? repo.fullName() : repo.fullName() + " - " + headline,
                orDefault(repo.summary()),
                dated,
                "/repos/" + repo.fullName());
    }

    PageMeta privacy() {
        return listed("개인정보 처리방침", defaults.description(), false, "/privacy");
    }

    PageMeta notFound() {
        return CommonModelAttributes.unlistedMeta(site, NOT_FOUND_TITLE, defaults.description(), false);
    }

    PageMeta serverError() {
        return CommonModelAttributes.unlistedMeta(site, SERVER_ERROR_TITLE, defaults.description(), false);
    }

    private PageMeta listed(String shareTitle, String description, boolean noindex, String path) {
        return noindex
                ? CommonModelAttributes.unlistedMeta(site, shareTitle, description, true)
                : CommonModelAttributes.indexedMeta(site, shareTitle, description, path);
    }

    private static String repoArchivePath(RepoArchiveView view) {
        PagerView pager = view.pager();
        boolean defaultSort = view.sorts().stream()
                .anyMatch(sort -> sort.selected() && sort.value().isEmpty());
        if (pager == null
                || !defaultSort
                || !view.category().isEmpty()
                || !view.language().isEmpty()) {
            return RepoArchiveQuery.ARCHIVE_URL;
        }
        return pager.pages().stream()
                .filter(PageLinkView::current)
                .map(PageLinkView::url)
                .findFirst()
                .orElse(RepoArchiveQuery.ARCHIVE_URL);
    }

    private String orDefault(@Nullable String description) {
        return description == null || description.isBlank() ? defaults.description() : description;
    }
}
