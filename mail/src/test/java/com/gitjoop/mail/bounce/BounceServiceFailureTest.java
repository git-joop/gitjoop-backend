package com.gitjoop.mail.bounce;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.gitjoop.core.config.GitjoopProperties;
import com.gitjoop.core.delivery.DeliveryRepository;
import com.gitjoop.core.ops.DailyOpsStats;
import com.gitjoop.core.subscription.SubscriberRepository;
import com.gitjoop.core.webhook.ProcessedWebhookEventRepository;
import jakarta.persistence.EntityManager;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.SimpleTransactionStatus;

/**
 * BE-024: 처리 트랜잭션이 실패한 뒤의 중복 판정 조회가 원래 예외를 가리지 않는지 확인한다. DB 대신 가짜 협력 객체를 쓴다.
 */
class BounceServiceFailureTest {

    static final String BODY = BounceServiceTest.bounced("re-1", "a@example.com", "Permanent");

    ProcessedWebhookEventRepository processed = mock(ProcessedWebhookEventRepository.class);
    EntityManager entityManager = mock(EntityManager.class);
    PlatformTransactionManager txManager = mock(PlatformTransactionManager.class);
    BounceService service;

    final IllegalStateException original = new IllegalStateException("처리 트랜잭션 실패");

    @BeforeEach
    void setUp() {
        when(txManager.getTransaction(any())).thenReturn(new SimpleTransactionStatus());
        doThrow(original).when(entityManager).persist(any());
        GitjoopProperties properties = mock(GitjoopProperties.class, RETURNS_DEEP_STUBS);
        when(properties.bounce().softBounceDeleteThreshold()).thenReturn(3);
        service = new BounceService(
                processed,
                mock(DeliveryRepository.class),
                mock(SubscriberRepository.class),
                entityManager,
                mock(DailyOpsStats.class),
                txManager,
                Clock.fixed(Instant.parse("2026-11-30T00:00:00Z"), ZoneOffset.UTC),
                properties);
    }

    @Test
    void 중복_판정_조회도_실패하면_원래_예외를_던지고_조회_예외는_suppressed에_있다() {
        IllegalStateException lookupFailure = new IllegalStateException("중복 판정 조회 실패");
        when(processed.existsById("msg_1")).thenReturn(false).thenThrow(lookupFailure);

        Throwable thrown = catchThrowable(() -> service.handle("msg_1", BODY));

        assertThat(thrown).isSameAs(original);
        assertThat(thrown.getSuppressed()).containsExactly(lookupFailure);
    }

    @Test
    void 중복이_아니라고_판정되면_원래_예외를_그대로_던진다() {
        when(processed.existsById("msg_1")).thenReturn(false);

        Throwable thrown = catchThrowable(() -> service.handle("msg_1", BODY));

        assertThat(thrown).isSameAs(original);
        assertThat(thrown.getSuppressed()).isEmpty();
    }

    @Test
    void 다른_요청이_먼저_저장했으면_중복으로_본다() {
        when(processed.existsById("msg_1")).thenReturn(false).thenReturn(true);

        assertThat(service.handle("msg_1", BODY)).isEqualTo(WebhookResult.DUPLICATE);
    }
}
