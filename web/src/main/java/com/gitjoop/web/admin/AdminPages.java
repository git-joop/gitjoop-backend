package com.gitjoop.web.admin;

import com.gitjoop.core.view.PageMeta;
import com.gitjoop.core.view.SiteView;
import com.gitjoop.web.common.CommonModelAttributes;

class AdminPages {

    static final String OVERVIEW = "admin/overview";
    static final String RUNS = "admin/runs";
    static final String RUN = "admin/run";
    static final String INPUT = "admin/input";
    static final String SETTINGS = "admin/settings";
    static final String CONFIRM = "admin/confirm";
    static final String REPOS = "admin/repos";
    static final String REPO = "admin/repo";
    static final String INQUIRIES = "admin/inquiries";

    private final SiteView site;
    private final String description;

    AdminPages(SiteView site) {
        this.site = site;
        this.description = CommonModelAttributes.defaultMeta(site).description();
    }

    PageMeta overview() {
        return titled("운영 현황");
    }

    PageMeta runs() {
        return titled("날짜별 상태");
    }

    PageMeta run(String dateLabel) {
        return titled(dateLabel);
    }

    PageMeta input() {
        return titled("AI 입력");
    }

    PageMeta settings() {
        return titled("설정 확인");
    }

    PageMeta confirm() {
        return titled("실행 확인");
    }

    PageMeta repos() {
        return titled("저장소");
    }

    PageMeta repo(String fullName) {
        return titled(fullName);
    }

    PageMeta inquiries() {
        return titled("문의");
    }

    private PageMeta titled(String screenName) {
        String title = screenName + " · 관리 · " + site.name();
        return new PageMeta(title, title, description, true, null);
    }
}
