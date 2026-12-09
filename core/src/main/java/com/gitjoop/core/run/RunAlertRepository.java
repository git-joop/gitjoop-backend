package com.gitjoop.core.run;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** {@link RunAlert} 기록 (BE-031). */
public interface RunAlertRepository extends JpaRepository<RunAlert, RunAlert.Key> {

    /** 여러 날의 알림 기록, 보낸 순(관리 페이지 A1·A2, F-035). */
    List<RunAlert> findByIdRunIdInOrderByAlertedAtAscIdAlertKeyAsc(Collection<Long> runIds);

    /**
     * 그날 그 알림 기록이 없으면 넣고 바로 커밋한다({@code REQUIRES_NEW}, 05-tickets.md §3.2). 동시에 불려도 한 쪽만 넣는다.
     *
     * @return 넣었으면 {@code true}(알림을 보낼 차례), 이미 있었으면 {@code false}
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    default boolean markIfAbsent(long runId, String key, Instant at) {
        return insertIfAbsent(runId, key, at) == 1;
    }

    /** {@code insert … on conflict do nothing}. 넣은 행 수(0 또는 1). */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    @Modifying
    @Query(
            value = "insert into run_alert (run_id, alert_key, alerted_at) values (:runId, :key, :at)"
                    + " on conflict do nothing",
            nativeQuery = true)
    int insertIfAbsent(@Param("runId") long runId, @Param("key") String key, @Param("at") Instant at);
}
