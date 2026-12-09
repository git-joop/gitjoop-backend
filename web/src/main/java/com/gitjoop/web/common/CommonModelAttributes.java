package com.gitjoop.web.common;

import com.gitjoop.core.view.PageMeta;
import com.gitjoop.core.view.SiteView;
import com.gitjoop.core.view.ThemeView;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ModelAttribute;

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
