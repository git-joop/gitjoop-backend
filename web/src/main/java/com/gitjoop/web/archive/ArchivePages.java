package com.gitjoop.web.archive;

import com.gitjoop.core.view.DigestView;
import com.gitjoop.core.view.PageMeta;
import com.gitjoop.core.view.RepoPageView;
import com.gitjoop.core.view.SiteView;
import com.gitjoop.web.common.CommonModelAttributes;

/**
 * 첫 화면·아카이브·레포 상세·처리방침·오류 화면의 템플릿 이름과 {@code meta}
 * (02-architecture.md §6.1 표·§6.2, 04-ui-design.md §7.4). 이 화면들은 모두 {@code noindex = false}다.
 */
class ArchivePages {

    static final String HOME = "pages/home";                    // W1
    static final String ARCHIVE_LIST = "pages/archive-list";    // W8
    static final String ARCHIVE_DETAIL = "pages/archive-detail"; // W9
    static final String REPO = "pages/repo";                    // W10
    static final String PRIVACY = "pages/privacy";              // W11
    static final String NOT_FOUND = "error/404";                // W12
    static final String SERVER_ERROR = "error/500";

    static final String NOT_FOUND_TITLE = "주울 게 없는 곳이에요";
    static final String SERVER_ERROR_TITLE = "잠시 문제가 생겼어요";

    private final SiteView site;
    private final PageMeta defaults;

    ArchivePages(SiteView site) {
        this.site = site;
        this.defaults = CommonModelAttributes.defaultMeta(site);
    }

    /** W1: 기본값 그대로({@code title = site.name}). */
    PageMeta home() {
        return defaults;
    }

    /** W8. */
    PageMeta archiveList() {
        return titled("아카이브");
    }

    /** W9: {@code 11월 25일 (수) · 깃줍}, 설명은 그날 미리보기 문구. */
    PageMeta archiveDetail(DigestView digest) {
        return new PageMeta(digest.dateLabel() + " · " + site.name(), orDefault(digest.preheader()), false);
    }

    /** W10: {@code owner/name · 깃줍}, 설명은 가장 최근 전체 소개의 한 줄 요약(없으면 기본값). */
    PageMeta repo(RepoPageView repo) {
        String oneLiner = repo.latestIntro() == null ? null : repo.latestIntro().oneLiner();
        return new PageMeta(repo.fullName() + " · " + site.name(), orDefault(oneLiner), false);
    }

    /** W11. */
    PageMeta privacy() {
        return titled("개인정보 처리방침");
    }

    /** W12 (404). */
    PageMeta notFound() {
        return titled(NOT_FOUND_TITLE);
    }

    /** 500. */
    PageMeta serverError() {
        return titled(SERVER_ERROR_TITLE);
    }

    private PageMeta titled(String screenTitle) {
        return new PageMeta(screenTitle + " · " + site.name(), defaults.description(), false);
    }

    private String orDefault(String description) {
        return description == null || description.isBlank() ? defaults.description() : description;
    }
}
