package com.gitjoop.core.run;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface DailyRunRepository extends JpaRepository<DailyRun, Long> {

    Optional<DailyRun> findByRunDate(LocalDate runDate);

    /**
     * 아카이브 목록(W8) 집계: {@code status}인 날마다 소개 행 수, 1위 소개 행(hook·분량·레포 이름), Trending 1위 이름.
     * 날짜 최신순. SQL 문 1개로 날 수와 상관없이 끝난다(BE-026).
     *
     * <p>1위 소개 행이 여럿인 비정상 데이터에서는 id가 가장 작은 행을 쓴다. Trending 순위는 스냅샷 안에서 유일하다
     * ({@code uk_trending_entry_rank}, 스냅샷은 하루 1개).
     */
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
    List<PublicDaySummary> findPublicDaySummaries(@Param("status") DailyRunStatus status);
}
