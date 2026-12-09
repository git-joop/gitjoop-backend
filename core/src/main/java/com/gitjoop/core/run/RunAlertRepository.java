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

public interface RunAlertRepository extends JpaRepository<RunAlert, RunAlert.Key> {

    List<RunAlert> findByIdRunIdInOrderByAlertedAtAscIdAlertKeyAsc(Collection<Long> runIds);

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    default boolean markIfAbsent(long runId, String key, Instant at) {
        return insertIfAbsent(runId, key, at) == 1;
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    @Modifying
    @Query(
            value = "insert into run_alert (run_id, alert_key, alerted_at) values (:runId, :key, :at)"
                    + " on conflict do nothing",
            nativeQuery = true)
    int insertIfAbsent(@Param("runId") long runId, @Param("key") String key, @Param("at") Instant at);
}
