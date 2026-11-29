package com.gitjoop.web.subscription;

import com.gitjoop.core.view.PageMeta;
import com.gitjoop.core.view.SiteView;
import com.gitjoop.web.common.CommonModelAttributes;

/**
 * 구독 관련 화면(W2~W7)의 템플릿 이름과 {@code meta} (02-architecture.md §6.1·§6.2, 04-ui-design.md §7.4).
 * 제목은 {@code {화면 제목} · {site.name}}이고, W3~W7은 {@code noindex = true}다. 설명은 기본값을 쓴다.
 */
class SubscriptionPages {

    static final String SUBSCRIBE = "pages/subscribe";
    static final String SUBSCRIBE_SENT = "pages/subscribe-sent";
    static final String VERIFY = "pages/verify";
    static final String VERIFY_DONE = "pages/verify-done";
    static final String VERIFY_EXPIRED = "pages/verify-expired";
    static final String UNSUBSCRIBE = "pages/unsubscribe";
    static final String UNSUBSCRIBE_DONE = "pages/unsubscribe-done";

    private final SiteView site;

    SubscriptionPages(SiteView site) {
        this.site = site;
    }

    /** 템플릿 이름에 맞는 {@code meta}. */
    PageMeta meta(String template) {
        return switch (template) {
            case SUBSCRIBE -> meta("구독하기", false);                       // W2
            case SUBSCRIBE_SENT -> meta("메일함을 확인해 주세요", true);       // W3
            case VERIFY -> meta("구독을 확인해 주세요", true);                 // W4a
            case VERIFY_DONE -> meta("구독이 완료됐어요", true);               // W4
            case VERIFY_EXPIRED -> meta("링크가 만료됐어요", true);            // W5
            case UNSUBSCRIBE -> meta("메일을 그만 받으시겠어요?", true);       // W6
            case UNSUBSCRIBE_DONE -> meta("수신 거부가 완료됐어요", true);     // W7
            default -> throw new IllegalArgumentException("구독 화면이 아님: " + template);
        };
    }

    private PageMeta meta(String screenTitle, boolean noindex) {
        String description = CommonModelAttributes.defaultMeta(site).description();
        return new PageMeta(screenTitle + " · " + site.name(), description, noindex);
    }
}
