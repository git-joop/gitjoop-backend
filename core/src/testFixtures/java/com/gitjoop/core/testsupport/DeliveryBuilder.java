package com.gitjoop.core.testsupport;

import com.gitjoop.core.delivery.Delivery;
import com.gitjoop.core.delivery.DeliveryStatus;
import com.gitjoop.core.run.DailyRun;
import com.gitjoop.core.subscription.Subscriber;
import jakarta.persistence.EntityManager;
import jakarta.persistence.Query;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;
import org.jspecify.annotations.Nullable;

/**
 * 테스트 준비용 발송 행({@link Delivery}) 빌더 (BE-087, design/06-code-rules.md B-17).
 *
 * <p>엔티티에는 변경 메서드가 없다(운영 코드는 발송 행을 리포지토리 갱신 쿼리로 바꾼다). 이 빌더는 리플렉션을 쓰지 않고, 운영 팩토리
 * ({@code forSubscriber}·{@code forOperator})로 만든 행을 저장한 뒤 칸 값(상태·메시지 ID 등)을 JPQL 갱신으로 DB에 쓰고 엔티티를 다시 읽는다.
 * {@link #save}는 트랜잭션 안에서 부른다({@code @DataJpaTest}의 테스트 메서드, {@code TransactionTemplate} 등).
 */
public final class DeliveryBuilder {

    private final Delivery delivery;
    private final Map<String, @Nullable Object> columns = new LinkedHashMap<>();

    private DeliveryBuilder(Delivery delivery) {
        this.delivery = delivery;
    }

    /** {@code Delivery.forSubscriber(run, subscriber, now)}로 시작하는 구독자 발송 행. */
    public static DeliveryBuilder forSubscriber(DailyRun run, Subscriber subscriber, Instant now) {
        return new DeliveryBuilder(Delivery.forSubscriber(
                Objects.requireNonNull(run, "run"),
                Objects.requireNonNull(subscriber, "subscriber"),
                Objects.requireNonNull(now, "now")));
    }

    /** {@code Delivery.forOperator(run, now)}로 시작하는 운영자(미리보기) 발송 행. */
    public static DeliveryBuilder forOperator(DailyRun run, Instant now) {
        return new DeliveryBuilder(
                Delivery.forOperator(Objects.requireNonNull(run, "run"), Objects.requireNonNull(now, "now")));
    }

    public DeliveryBuilder status(DeliveryStatus status) {
        return column("status", Objects.requireNonNull(status, "status"));
    }

    public DeliveryBuilder messageId(@Nullable String messageId) {
        return column("messageId", messageId);
    }

    public DeliveryBuilder failureReason(@Nullable String failureReason) {
        return column("failureReason", failureReason);
    }

    public DeliveryBuilder sendingAt(@Nullable Instant sendingAt) {
        return column("sendingAt", sendingAt);
    }

    public DeliveryBuilder sentAt(@Nullable Instant sentAt) {
        return column("sentAt", sentAt);
    }

    /** 행을 저장하고({@code persist}) 칸 값을 DB에 쓴 뒤, 엔티티를 DB 값으로 다시 읽어 돌려준다. 트랜잭션 안에서 부른다. */
    public Delivery save(EntityManager em) {
        Objects.requireNonNull(em, "em");
        em.persist(delivery);
        if (!columns.isEmpty()) {
            em.flush();
            String assignments = columns.keySet().stream()
                    .map(name -> "d." + name + " = :" + name)
                    .collect(Collectors.joining(", "));
            Query update = em.createQuery("update Delivery d set " + assignments + " where d.id = :id");
            columns.forEach(update::setParameter);
            update.setParameter("id", delivery.getId());
            update.executeUpdate();
            em.refresh(delivery);
        }
        return delivery;
    }

    private DeliveryBuilder column(String attribute, @Nullable Object value) {
        columns.put(attribute, value);
        return this;
    }
}
