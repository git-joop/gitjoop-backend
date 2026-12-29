package com.gitjoop.core.describe;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface RepoDescriptionCallRepository extends JpaRepository<RepoDescriptionCall, Long> {

    boolean existsByRepoIdAndCallDate(long repoId, LocalDate callDate);

    Optional<RepoDescriptionCall> findFirstByRepoIdAndKindNotOrderByIdDesc(long repoId, DescriptionCallKind kind);

    List<RepoDescriptionCall> findByRepoIdOrderByIdDesc(long repoId, Limit limit);

    @Query(
            value = "select distinct on (c.repo_id) c.* from repo_description_call c where c.repo_id in (:repoIds)"
                    + " order by c.repo_id, c.id desc",
            nativeQuery = true)
    List<RepoDescriptionCall> findLatestIn(@Param("repoIds") Collection<Long> repoIds);

    @Query("select new com.gitjoop.core.describe.DateCost(c.callDate, sum(c.costUsd)) from RepoDescriptionCall c"
            + " where c.callDate between :from and :to and c.costUsd is not null group by c.callDate")
    List<DateCost> sumDescriptionCostsByDate(@Param("from") LocalDate from, @Param("to") LocalDate to);

    @Query("select new com.gitjoop.core.describe.DateCost(r.runDate, sum(i.costUsd)) from Introduction i join i.run r"
            + " where r.runDate between :from and :to and i.costUsd is not null group by r.runDate")
    List<DateCost> sumIntroductionCostsByDate(@Param("from") LocalDate from, @Param("to") LocalDate to);

    default Map<LocalDate, DailyAiCost> dailyAiCosts(LocalDate from, LocalDate to) {
        Map<LocalDate, DailyAiCost> costs = new HashMap<>();
        for (DateCost c : sumIntroductionCostsByDate(from, to)) {
            costs.merge(c.date(), new DailyAiCost(c.costUsd(), BigDecimal.ZERO), DailyAiCost::plus);
        }
        for (DateCost c : sumDescriptionCostsByDate(from, to)) {
            costs.merge(c.date(), new DailyAiCost(BigDecimal.ZERO, c.costUsd()), DailyAiCost::plus);
        }
        return costs;
    }

    default DailyAiCost dailyAiCostOn(LocalDate date) {
        return dailyAiCosts(date, date).getOrDefault(date, DailyAiCost.ZERO);
    }

    default BigDecimal dailyAiCost(LocalDate date) {
        return dailyAiCostOn(date).total();
    }
}
