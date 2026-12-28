package com.gitjoop.core.run;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface DailyRunRepository extends JpaRepository<DailyRun, Long> {

    DailyRunStatus PUBLIC_STATUS = DailyRunStatus.SENT;

    Optional<DailyRun> findByRunDate(LocalDate runDate);

    List<DailyRun> findAllByOrderByRunDateDesc(Limit limit);

    List<DailyRun> findByStatusOrderByRunDateAsc(DailyRunStatus status);

    default Optional<DailyRun> findLatestPublic() {
        return findFirstByStatusOrderByRunDateDesc(PUBLIC_STATUS);
    }

    default Optional<DailyRun> findPublicByRunDate(LocalDate runDate) {
        return findByRunDateAndStatus(runDate, PUBLIC_STATUS);
    }

    default List<LocalDate> findPublicDatesNewestFirst() {
        return findRunDatesByStatus(PUBLIC_STATUS);
    }

    @Query("select r.runDate from DailyRun r where r.status = :status order by r.runDate desc")
    List<LocalDate> findRunDatesByStatus(@Param("status") DailyRunStatus status);

    Optional<DailyRun> findFirstByStatusOrderByRunDateDesc(DailyRunStatus status);

    Optional<DailyRun> findByRunDateAndStatus(LocalDate runDate, DailyRunStatus status);
}
