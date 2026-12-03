package com.gitjoop.core.delivery;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface DeliveryRepository extends JpaRepository<Delivery, Long> {

    Optional<Delivery> findByMessageId(String messageId);

    /** 여러 날의 발송 행을 날·받는 사람 종류·상태로 묶은 개수(관리 페이지 A1·A2, F-035). 날 수와 상관없이 SQL 문 1개다. */
    @Query("select new com.gitjoop.core.delivery.DeliveryCount(d.run.id, d.recipientKind, d.status, count(d))"
            + " from Delivery d where d.run.id in :runIds group by d.run.id, d.recipientKind, d.status")
    List<DeliveryCount> countByRunIds(@Param("runIds") Collection<Long> runIds);
}
