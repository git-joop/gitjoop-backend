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

    private static final String SUBSCRIBE_DESCRIPTION = "이메일 주소만 적으면 매일 아침 8시에 새로운 저장소를 한국어로 주워다 드려요. 무료예요.";

    private final SiteView site;

    SubscriptionPages(SiteView site) {
        this.site = site;
    }

    PageMeta meta(String template) {
        return switch (template) {
            case SUBSCRIBE -> CommonModelAttributes.indexedMeta(site, "구독하기", SUBSCRIBE_DESCRIPTION, "/subscribe");
            case SUBSCRIBE_SENT -> noindex("메일함을 확인해 주세요");
            case VERIFY -> noindex("구독을 확인해 주세요");
            case VERIFY_DONE -> noindex("구독이 완료됐어요");
            case VERIFY_EXPIRED -> noindex("링크가 만료됐어요");
            case UNSUBSCRIBE -> noindex("메일을 그만 받으시겠어요?");
            case UNSUBSCRIBE_DONE -> noindex("수신 거부가 완료됐어요");
            default -> throw new IllegalArgumentException("구독 화면이 아님: " + template);
        };
    }

    private PageMeta noindex(String screenTitle) {
        String description = CommonModelAttributes.defaultMeta(site).description();
        return CommonModelAttributes.unlistedMeta(site, screenTitle, description, true);
    }
}
