package com.gitjoop.web.common;

import com.gitjoop.core.config.GitjoopProperties;
import com.gitjoop.core.view.PageMeta;
import com.gitjoop.core.view.SiteView;
import com.gitjoop.core.view.ThemeView;
import org.jspecify.annotations.Nullable;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ModelAttribute;

@ControllerAdvice
public class CommonModelAttributes {

    static final String DEFAULT_DESCRIPTION = "GitHub 탑10에 새로 올라온 저장소가 뭘 하는 건지, 왜 뜨는지 한국어로 풀어 매일 아침 8시에 메일로 보내 드려요.";

    private final SiteView site;
    private final ThemeView theme;
    private final @Nullable String naverSiteVerification;

    public CommonModelAttributes(SiteView site, ThemeView theme, GitjoopProperties properties) {
        this.site = site;
        this.theme = theme;
        this.naverSiteVerification = properties.site().naverVerification();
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

    @ModelAttribute("naverSiteVerification")
    public @Nullable String naverSiteVerification() {
        return naverSiteVerification;
    }

    public static PageMeta defaultMeta(SiteView site) {
        return new PageMeta(site.name(), site.name(), DEFAULT_DESCRIPTION, false, null);
    }

    public static PageMeta indexedMeta(SiteView site, String shareTitle, String description, String path) {
        return new PageMeta(withSiteName(site, shareTitle), shareTitle, description, false, site.baseUrl() + path);
    }

    public static PageMeta unlistedMeta(SiteView site, String shareTitle, String description, boolean noindex) {
        return new PageMeta(withSiteName(site, shareTitle), shareTitle, description, noindex, null);
    }

    private static String withSiteName(SiteView site, String shareTitle) {
        return shareTitle + " · " + site.name();
    }
}
