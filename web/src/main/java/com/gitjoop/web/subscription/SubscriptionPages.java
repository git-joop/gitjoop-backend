package com.gitjoop.web.subscription;

import com.gitjoop.core.view.PageMeta;
import com.gitjoop.core.view.SiteView;
import com.gitjoop.web.common.CommonModelAttributes;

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

    PageMeta meta(String template) {
        return switch (template) {
            case SUBSCRIBE -> meta("구독하기", false);
            case SUBSCRIBE_SENT -> meta("메일함을 확인해 주세요", true);
            case VERIFY -> meta("구독을 확인해 주세요", true);
            case VERIFY_DONE -> meta("구독이 완료됐어요", true);
            case VERIFY_EXPIRED -> meta("링크가 만료됐어요", true);
            case UNSUBSCRIBE -> meta("메일을 그만 받으시겠어요?", true);
            case UNSUBSCRIBE_DONE -> meta("수신 거부가 완료됐어요", true);
            default -> throw new IllegalArgumentException("구독 화면이 아님: " + template);
        };
    }

    private PageMeta meta(String screenTitle, boolean noindex) {
        String description = CommonModelAttributes.defaultMeta(site).description();
        return new PageMeta(screenTitle + " · " + site.name(), description, noindex);
    }
}
