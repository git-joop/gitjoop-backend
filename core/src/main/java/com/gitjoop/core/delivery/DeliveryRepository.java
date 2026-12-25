package com.gitjoop.core.delivery;

import com.gitjoop.core.run.DailyRun;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.jspecify.annotations.Nullable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface DeliveryRepository extends JpaRepository<Delivery, Long> {

    Optional<Delivery> findByMessageId(String messageId);

    @Query("select new com.gitjoop.core.delivery.DeliveryCount(d.run.id, d.recipientKind, d.status, count(d))"
            + " from Delivery d where d.run.id in :runIds group by d.run.id, d.recipientKind, d.status")
    List<DeliveryCount> countByRunIds(@Param("runIds") Collection<Long> runIds);

    @Query("select count(d) from Delivery d where d.run = :run")
    long countOfRun(@Param("run") DailyRun run);

    @Query("select d.id from Delivery d where d.run.id = :runId and d.status = :status order by d.id")
    List<Long> findIdsOfRunByStatus(@Param("runId") long runId, @Param("status") DeliveryStatus status);

    @Modifying
    @Query("update Delivery d set d.status = :to, d.sendingAt = :now where d.id = :id and d.status = :from")
    int markSendingIfStatus(
            @Param("id") long id,
            @Param("from") DeliveryStatus from,
            @Param("to") DeliveryStatus to,
            @Param("now") Instant now);

    @Query("select new com.gitjoop.core.delivery.DeliveryRecipient(d.recipientKind, s.id, s.email, s.unsubscribeToken)"
            + " from Delivery d left join d.subscriber s where d.id = :id")
    Optional<DeliveryRecipient> findRecipient(@Param("id") long id);

    @Modifying
    @Query("update Delivery d set d.status = :status, d.sentAt = :now, d.messageId = :messageId where d.id = :id")
    int markSent(
            @Param("id") long id,
            @Param("status") DeliveryStatus status,
            @Param("now") Instant now,
            @Param("messageId") @Nullable String messageId);

    @Modifying
    @Query("update Delivery d set d.status = :status, d.failureReason = :reason where d.id = :id")
    int markFailed(@Param("id") long id, @Param("status") DeliveryStatus status, @Param("reason") String reason);

    @Modifying
    @Query("update Delivery d set d.status = :to, d.failureReason = :reason"
            + " where d.run.id = :runId and (d.id = :id or d.status = :pending)")
    int markFailedWithPending(
            @Param("runId") long runId,
            @Param("id") long id,
            @Param("pending") DeliveryStatus pending,
            @Param("to") DeliveryStatus to,
            @Param("reason") String reason);

    @Query("select new com.gitjoop.core.delivery.DeliveryFailure(d.recipientKind, s.id, d.failureReason)"
            + " from Delivery d left join d.subscriber s where d.run.id = :runId and d.status = :status order by d.id")
    List<DeliveryFailure> findFailuresOfRun(@Param("runId") long runId, @Param("status") DeliveryStatus status);
}
