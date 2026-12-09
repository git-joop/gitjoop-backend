package com.gitjoop.batch.schedule;

import com.gitjoop.core.subscription.SubscriptionService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;

public class PendingSubscriptionCleanup {

    private static final Logger log = LoggerFactory.getLogger(PendingSubscriptionCleanup.class);

    private final SubscriptionService subscriptions;

    public PendingSubscriptionCleanup(SubscriptionService subscriptions) {
        this.subscriptions = subscriptions;
    }

    @Scheduled(fixedDelayString = "${gitjoop.schedule.pending-cleanup-interval:1h}")
    public void cleanup() {
        try {
            subscriptions.deleteExpiredPending();
        } catch (RuntimeException e) {
            log.error("미인증 신청 정리 실패", e);
        }
    }
}
