package com.gitjoop.web.admin;

import com.gitjoop.core.view.PageMeta;
import com.gitjoop.core.view.SiteView;
import com.gitjoop.web.common.CommonModelAttributes;

/**
 * 관리 화면의 템플릿 이름(02-architecture.md §6.5 "화면과 경로")과 {@code meta}. 관리 화면은 모두 {@code noindex = true}이고
 * 제목은 {@code {화면 이름} · 관리 · {site.name}}이다. 설명은 공통 기본값을 그대로 쓴다.
 */
class AdminPages {

    static final String RUNS = "admin/runs";         // A1
    static final String RUN = "admin/run";           // A2
    static final String INPUT = "admin/input";       // A4
    static final String SETTINGS = "admin/settings"; // A5
    static final String CONFIRM = "admin/confirm";   // 배치 실행 확인

    private final SiteView site;
    private final String description;

    AdminPages(SiteView site) {
        this.site = site;
        this.description = CommonModelAttributes.defaultMeta(site).description();
    }

    /** A1. */
    PageMeta runs() {
        return titled("날짜별 상태");
    }

    /** A2: 화면 이름은 그날 날짜 라벨({@code 12월 1일 (화)}). */
    PageMeta run(String dateLabel) {
        return titled(dateLabel);
    }

    /** A4. */
    PageMeta input() {
        return titled("AI 입력");
    }

    /** A5. */
    PageMeta settings() {
        return titled("설정 확인");
    }

    /** 배치 실행 확인. */
    PageMeta confirm() {
        return titled("실행 확인");
    }

    private PageMeta titled(String screenName) {
        return new PageMeta(screenName + " · 관리 · " + site.name(), description, true);
    }
}
