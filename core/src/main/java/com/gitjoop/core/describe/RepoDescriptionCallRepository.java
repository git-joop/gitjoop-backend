package com.gitjoop.core.describe;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import org.jspecify.annotations.Nullable;
import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface RepoDescriptionCallRepository extends JpaRepository<RepoDescriptionCall, Long> {

    boolean existsByRepoIdAndCallDate(long repoId, LocalDate callDate);

    Optional<RepoDescriptionCall> findFirstByRepoIdOrderByIdDesc(long repoId);

    Optional<RepoDescriptionCall> findFirstByRepoIdAndKindNotOrderByIdDesc(long repoId, DescriptionCallKind kind);

    List<RepoDescriptionCall> findByRepoIdOrderByIdDesc(long repoId);

    List<RepoDescriptionCall> findByRepoIdOrderByIdDesc(long repoId, Limit limit);

    @Query(
            value = "select distinct on (c.repo_id) c.* from repo_description_call c where c.repo_id in (:repoIds)"
                    + " order by c.repo_id, c.id desc",
            nativeQuery = true)
    List<RepoDescriptionCall> findLatestIn(@Param("repoIds") Collection<Long> repoIds);

    @Query("select sum(c.costUsd) from RepoDescriptionCall c where c.callDate = :date")
    @Nullable BigDecimal sumCostUsdOn(@Param("date") LocalDate date);

    @Query("select sum(i.costUsd) from Introduction i where i.run.runDate = :date")
    @Nullable BigDecimal sumIntroductionCostUsdOn(@Param("date") LocalDate date);

    default BigDecimal dailyAiCost(LocalDate date) {
        return Objects.requireNonNullElse(sumIntroductionCostUsdOn(date), BigDecimal.ZERO)
                .add(Objects.requireNonNullElse(sumCostUsdOn(date), BigDecimal.ZERO));
    }
}
