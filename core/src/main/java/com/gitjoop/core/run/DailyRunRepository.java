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

    default List<PublicDaySummary> findPublicDaySummaries() {
        return findDaySummariesByStatus(PUBLIC_STATUS);
    }

    Optional<DailyRun> findFirstByStatusOrderByRunDateDesc(DailyRunStatus status);

    Optional<DailyRun> findByRunDateAndStatus(LocalDate runDate, DailyRunStatus status);

    @Query("""
            select new com.gitjoop.core.run.PublicDaySummary(
                r.runDate,
                (select count(i) from Introduction i where i.run = r),
                f.finalVolume, f.volume, f.hook, fr.owner, fr.name,
                (select e.repo.fullName from TrendingEntry e where e.snapshot.run = r and e.rank = 1))
            from DailyRun r
                left join Introduction f on f.run = r and f.id =
                    (select min(i1.id) from Introduction i1 where i1.run = r and i1.rank = 1)
                left join f.repo fr
            where r.status = :status
            order by r.runDate desc
            """)
    List<PublicDaySummary> findDaySummariesByStatus(@Param("status") DailyRunStatus status);
}
