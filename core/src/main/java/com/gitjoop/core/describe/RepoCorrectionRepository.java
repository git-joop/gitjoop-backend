package com.gitjoop.core.describe;

import java.time.LocalDate;
import org.jspecify.annotations.Nullable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface RepoCorrectionRepository extends JpaRepository<RepoCorrection, Long> {

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(value = """
                    insert into repo_correction (repo_id, category, category_date, summary, summary_date)
                    values (:repoId, :category, :categoryDate, :summary, :summaryDate)
                    on conflict (repo_id) do update
                    set category = excluded.category,
                        category_date = excluded.category_date,
                        summary = excluded.summary,
                        summary_date = excluded.summary_date
                    """, nativeQuery = true)
    int put(
            @Param("repoId") long repoId,
            @Param("category") @Nullable String category,
            @Param("categoryDate") @Nullable LocalDate categoryDate,
            @Param("summary") @Nullable String summary,
            @Param("summaryDate") @Nullable LocalDate summaryDate);

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("delete from RepoCorrection c where c.repoId = :repoId")
    int clear(@Param("repoId") long repoId);
}
