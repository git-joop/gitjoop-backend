package com.gitjoop.core.run;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface DailyRunRepository extends JpaRepository<DailyRun, Long> {

    /**
     * 공개된 날의 상태. 웹에 나오는 날은 {@code daily_run.status = SENT}(미리보기로 보낸 날 포함)뿐이다
     * (02-architecture.md §1.3, DEC-12, F-011). 공개 조건은 이 값 한 곳에 두고, 이름에 {@code Public}이 붙은
     * 리포지토리 메서드(이 인터페이스와 {@code IntroductionRepository}·{@code TrendingEntryRepository})가 쓴다.
     */
    DailyRunStatus PUBLIC_STATUS = DailyRunStatus.SENT;

    Optional<DailyRun> findByRunDate(LocalDate runDate);

    /** 모든 상태의 행, 날짜 최신순으로 {@code limit}개까지(관리 페이지 A1, F-035). */
    List<DailyRun> findAllByOrderByRunDateDesc(Limit limit);

    /** 상태가 {@code status}인 행 전부, 날짜순(배치 재시작 때 {@code SENDING}에 머문 날 찾기). */
    List<DailyRun> findByStatusOrderByRunDateAsc(DailyRunStatus status);

    /** 가장 최근 공개된 날(W1). */
    default Optional<DailyRun> findLatestPublic() {
        return findFirstByStatusOrderByRunDateDesc(PUBLIC_STATUS);
    }

    /** 그날이 공개된 날이면 그 행(W9). */
    default Optional<DailyRun> findPublicByRunDate(LocalDate runDate) {
        return findByRunDateAndStatus(runDate, PUBLIC_STATUS);
    }

    /** 공개된 날마다 아카이브 목록(W8) 한 줄 집계, 날짜 최신순. {@link #findDaySummariesByStatus} 참고. */
    default List<PublicDaySummary> findPublicDaySummaries() {
        return findDaySummariesByStatus(PUBLIC_STATUS);
    }

    /** {@link #findLatestPublic}이 쓴다. */
    Optional<DailyRun> findFirstByStatusOrderByRunDateDesc(DailyRunStatus status);

    /** {@link #findPublicByRunDate}가 쓴다. */
    Optional<DailyRun> findByRunDateAndStatus(LocalDate runDate, DailyRunStatus status);

    /**
     * 아카이브 목록(W8) 집계: {@code status}인 날마다 소개 행 수, 1위 소개 행(hook·분량·레포 이름), Trending 1위 이름.
     * 날짜 최신순. SQL 문 1개로 날 수와 상관없이 끝난다(BE-026). 공개된 날은 {@link #findPublicDaySummaries}로 읽는다.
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
    List<PublicDaySummary> findDaySummariesByStatus(@Param("status") DailyRunStatus status);
}
