package com.gitjoop.core.describe;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import org.jspecify.annotations.Nullable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface RepoDescriptionCallRepository extends JpaRepository<RepoDescriptionCall, Long> {

    boolean existsByRepoIdAndCallDate(long repoId, LocalDate callDate);

    Optional<RepoDescriptionCall> findFirstByRepoIdOrderByIdDesc(long repoId);

    Optional<RepoDescriptionCall> findFirstByRepoIdAndKindNotOrderByIdDesc(long repoId, DescriptionCallKind kind);

    List<RepoDescriptionCall> findByRepoIdOrderByIdDesc(long repoId);

    @Query("select sum(c.costUsd) from RepoDescriptionCall c where c.callDate = :date")
    @Nullable BigDecimal sumCostUsdOn(@Param("date") LocalDate date);

    @Query("select sum(i.costUsd) from Introduction i where i.run.runDate = :date")
    @Nullable BigDecimal sumIntroductionCostUsdOn(@Param("date") LocalDate date);

    default BigDecimal dailyAiCost(LocalDate date) {
        return Objects.requireNonNullElse(sumIntroductionCostUsdOn(date), BigDecimal.ZERO)
                .add(Objects.requireNonNullElse(sumCostUsdOn(date), BigDecimal.ZERO));
    }
}
