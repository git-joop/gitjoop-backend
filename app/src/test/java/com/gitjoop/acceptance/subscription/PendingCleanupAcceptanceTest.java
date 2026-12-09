package com.gitjoop.acceptance.subscription;

import static org.assertj.core.api.Assertions.assertThat;

import com.gitjoop.batch.schedule.PendingSubscriptionCleanup;
import com.gitjoop.core.subscription.SubscriptionService;
import java.time.Duration;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * 미인증 신청 정리 인수 테스트 (TE-002, F-005). 시계를 옮긴 뒤 정리 작업을 직접 실행한다.
 * 인수 테스트는 스케줄러를 끄므로({@code gitjoop.schedule.enabled=false}) 주기 작업 빈이 없다.
 * 그래서 같은 작업 클래스({@link PendingSubscriptionCleanup})를 앱의 {@link SubscriptionService}로 만들어 부른다.
 */
class PendingCleanupAcceptanceTest extends SubscriptionAcceptanceSupport {

    private static final Duration TTL = Duration.ofHours(24);

    @Autowired
    SubscriptionService subscriptionService;

    private PendingSubscriptionCleanup cleanup;

    @BeforeEach
    void setUpCleanup() {
        cleanup = new PendingSubscriptionCleanup(subscriptionService);
    }

    @Test
    void F005_24시간_안에_인증하지_않은_신청은_삭제한다() throws Exception {
        String token = subscribeAndGetToken("pending@example.test");

        clock.advance(TTL);
        cleanup.cleanup();
        assertThat(subscriber("pending@example.test")).as("24시간 그 순간까지는 남는다").isNotNull();

        clock.advance(Duration.ofSeconds(1));
        cleanup.cleanup();
        assertThat(subscriber("pending@example.test")).isNull();
        assertThat(viewName(openLink(token))).isEqualTo("pages/verify-expired");
    }

    @Test
    void F005_인증을_마친_구독자는_삭제하지_않는다() throws Exception {
        subscribeAndActivate("active@example.test");
        subscribeAndGetToken("pending@example.test");

        clock.advance(TTL.plusDays(3));
        cleanup.cleanup();

        assertThat(status("active@example.test")).isEqualTo("ACTIVE");
        assertThat(subscriber("pending@example.test")).isNull();
        assertThat(subscriberCount()).isEqualTo(1);
    }

    @Test
    void F005_24시간이_지나지_않은_신청은_남긴다() throws Exception {
        subscribeAndGetToken("old@example.test");
        clock.advance(Duration.ofHours(12));
        subscribeAndGetToken("young@example.test");

        clock.advance(Duration.ofHours(12).plusSeconds(1)); // old: 24시간 1초, young: 12시간 1초
        cleanup.cleanup();

        assertThat(subscriber("old@example.test")).isNull();
        assertThat(status("young@example.test")).isEqualTo("PENDING");
    }

    @Test
    void F005_다시_신청했으면_마지막_인증_메일부터_24시간을_센다() throws Exception {
        subscribeAndGetToken("pending@example.test");
        clock.advance(Duration.ofHours(20));
        subscribeAndGetToken("pending@example.test");

        clock.advance(Duration.ofHours(5)); // 첫 신청 후 25시간, 다시 신청 후 5시간
        cleanup.cleanup();
        assertThat(subscriber("pending@example.test")).isNotNull();

        clock.advance(Duration.ofHours(19).plusSeconds(1)); // 다시 신청 후 24시간 1초
        cleanup.cleanup();
        assertThat(subscriber("pending@example.test")).isNull();
    }

    @Test
    void F005_삭제된_주소는_다시_신청하면_새로_신청된다() throws Exception {
        subscribeAndGetToken("pending@example.test");
        clock.advance(TTL.plusSeconds(1));
        cleanup.cleanup();

        String token = subscribeAndGetToken("pending@example.test");

        assertThat(status("pending@example.test")).isEqualTo("PENDING");
        assertThat(viewName(confirm(token))).isEqualTo("pages/verify-done");
    }
}
