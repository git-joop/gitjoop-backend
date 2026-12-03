package com.gitjoop.core.trending;

import com.gitjoop.core.run.DailyRun;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface TrendingSnapshotRepository extends JpaRepository<TrendingSnapshot, Long> {

    Optional<TrendingSnapshot> findByRun(DailyRun run);

    /** 여러 날의 수집 기록(관리 페이지 A1·A2, F-035). 스냅샷은 하루 1개다. */
    List<TrendingSnapshot> findByRunIdIn(Collection<Long> runIds);

    /**
     * 직전 수집: {@code runDate}보다 이전 날짜의 가장 최근 <b>성공</b> 스냅샷(날 함께). 실패한 스냅샷은 나오지 않는다
     * (planning/03 §3.1, F-015). 수집 단계가 {@code daily_run.previous_success_run_date}를 채울 때만 쓰고, 다른 단계는
     * 그 칸을 읽는다(02-architecture.md §2.3).
     */
    default Optional<TrendingSnapshot> findLatestSuccessBefore(LocalDate runDate) {
        return findSuccessBefore(runDate, Limit.of(1)).stream().findFirst();
    }

    /** {@link #findLatestSuccessBefore}가 쓴다. 날짜 최신순. */
    @Query("select s from TrendingSnapshot s join fetch s.run r where s.success = true and r.runDate < :runDate"
            + " order by r.runDate desc")
    List<TrendingSnapshot> findSuccessBefore(@Param("runDate") LocalDate runDate, Limit limit);
}
