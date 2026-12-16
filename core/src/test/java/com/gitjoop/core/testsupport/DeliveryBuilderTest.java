package com.gitjoop.core.testsupport;

import static org.assertj.core.api.Assertions.assertThat;

import com.gitjoop.core.delivery.Delivery;
import com.gitjoop.core.delivery.DeliveryStatus;
import com.gitjoop.core.delivery.RecipientKind;
import com.gitjoop.core.run.DailyRun;
import com.gitjoop.core.run.DailyRunStatus;
import com.gitjoop.core.subscription.Subscriber;
import jakarta.persistence.EntityManager;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.TestPropertySource;

/** 테스트 준비용 발송 행 빌더 (BE-087): 운영 팩토리로 만든 행에 칸 값이 DB와 엔티티 모두에 들어간다. */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import(PostgresContainerConfiguration.class)
@TestPropertySource(properties = "spring.jpa.hibernate.ddl-auto=validate")
class DeliveryBuilderTest {

    private static final Instant NOW = Instant.parse("2026-12-15T21:00:00Z");
    private static final LocalDate DAY = LocalDate.of(2026, 12, 16);

    @Autowired
    EntityManager em;

    @Autowired
    JdbcTemplate jdbc;

    DailyRun run;
    Subscriber subscriber;

    @BeforeEach
    void setUp() {
        new DatabaseCleaner(jdbc).clean();
        run = new DailyRun(DAY, DailyRunStatus.SENT, NOW);
        em.persist(run);
        subscriber = new Subscriber("a@example.com", "token-a", NOW);
        em.persist(subscriber);
    }

    @Test
    void 칸_값이_없으면_운영_팩토리_그대로_저장한다() {
        Delivery d = DeliveryBuilder.forSubscriber(run, subscriber, NOW).save(em);

        assertThat(d.getId()).isNotNull();
        assertThat(d.getRecipientKind()).isEqualTo(RecipientKind.SUBSCRIBER);
        assertThat(d.getStatus()).isEqualTo(DeliveryStatus.PENDING);
        assertThat(d.getMessageId()).isNull();
    }

    @Test
    void 칸_값은_저장_뒤_DB에_쓰고_엔티티도_그_값이다() {
        Delivery d = DeliveryBuilder.forOperator(run, NOW)
                .status(DeliveryStatus.FAILED)
                .messageId("msg-1")
                .failureReason("거절")
                .sendingAt(NOW)
                .sentAt(NOW)
                .save(em);

        assertThat(d.getRecipientKind()).isEqualTo(RecipientKind.OPERATOR);
        assertThat(d.getStatus()).isEqualTo(DeliveryStatus.FAILED);
        assertThat(d.getMessageId()).isEqualTo("msg-1");
        assertThat(d.getFailureReason()).isEqualTo("거절");
        assertThat(d.getSendingAt()).isEqualTo(NOW);
        assertThat(d.getSentAt()).isEqualTo(NOW);
        Map<String, Object> row =
                jdbc.queryForMap("select status, message_id, failure_reason from delivery where id = ?", d.getId());
        assertThat(row)
                .containsEntry("status", "FAILED")
                .containsEntry("message_id", "msg-1")
                .containsEntry("failure_reason", "거절");
    }
}
