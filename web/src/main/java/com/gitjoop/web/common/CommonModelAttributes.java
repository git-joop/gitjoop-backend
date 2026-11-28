package com.gitjoop.web.common;

import com.gitjoop.core.view.PageMeta;
import com.gitjoop.core.view.SiteView;
import com.gitjoop.core.view.ThemeView;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ModelAttribute;

/**
 * 모든 화면의 공통 모델 속성 {@code site}, {@code theme}, {@code meta} (02-architecture.md §6.1).
 * {@code meta}는 기본값이고, 화면 컨트롤러가 같은 이름으로 넣으면 그 값이 쓰인다.
 */
@ControllerAdvice
public class CommonModelAttributes {

    static final String DEFAULT_DESCRIPTION = "GitHub Trending을 매일 한국어로 정리해 메일로 보내 드려요.";

    private final SiteView site;
    private final ThemeView theme;

    public CommonModelAttributes(SiteView site, ThemeView theme) {
        this.site = site;
        this.theme = theme;
    }

    @ModelAttribute("site")
    public SiteView site() {
        return site;
    }

    @ModelAttribute("theme")
    public ThemeView theme() {
        return theme;
    }

    @ModelAttribute("meta")
    public PageMeta meta() {
        return defaultMeta(site);
    }

    public static PageMeta defaultMeta(SiteView site) {
        return new PageMeta(site.name(), DEFAULT_DESCRIPTION, false);
    }
}
