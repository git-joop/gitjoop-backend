package com.gitjoop.core.intro;

import com.gitjoop.core.repo.Repo;
import com.gitjoop.core.run.DailyRun;
import com.gitjoop.core.run.DailyRunRepository;
import com.gitjoop.core.run.DailyRunStatus;
import java.math.BigDecimal;
import java.util.Collection;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface IntroductionRepository extends JpaRepository<Introduction, Long> {

    /** 그날 소개 행 전부(레포 함께), 순위순. */
    @Query("select i from Introduction i join fetch i.repo where i.run = :run order by i.rank")
    List<Introduction> findByRunOrderByRankAsc(@Param("run") DailyRun run);

    /** 그날 소개 행 중 분석 상태가 {@code status}인 것(레포 함께), 순위순(AI 분석 대상). */
    @Query("select i from Introduction i join fetch i.repo"
            + " where i.run = :run and i.analysisStatus = :status order by i.rank")
    List<Introduction> findOfRunByAnalysisStatus(@Param("run") DailyRun run, @Param("status") AnalysisStatus status);

    /** 그날 누적 AI 비용(저장된 {@code cost_usd} 합). 비용이 있는 행이 없으면 {@code null} (02-architecture.md §4.2). */
    @Query("select sum(i.costUsd) from Introduction i where i.run.id = :runId")
    BigDecimal sumCostUsdOfRun(@Param("runId") long runId);

    /**
     * 여러 날의 소개 행을 날·분량·최종 분량·짧은 소개 사유로 묶은 개수와 비용 합(관리 페이지 A1·A2, F-035). 날 수와 상관없이
     * SQL 문 1개다.
     */
    @Query("select new com.gitjoop.core.intro.IntroCount(i.run.id, i.finalVolume, i.volume, i.shortReason,"
            + " count(i), sum(i.costUsd)) from Introduction i where i.run.id in :runIds"
            + " group by i.run.id, i.finalVolume, i.volume, i.shortReason")
    List<IntroCount> countByRunIds(@Param("runIds") Collection<Long> runIds);

    /** 그날 소개 행이 하나라도 있는지(선별 재실행 멱등). */
    boolean existsByRun(DailyRun run);

    /** 그날 소개 행 중 {@code repo}의 것(레포 함께). 소개 행은 (날, 레포)마다 하나다({@code uk_introduction_run_repo}). */
    @Query("select i from Introduction i join fetch i.repo where i.run = :run and i.repo = :repo order by i.rank")
    List<Introduction> findOfRunForRepo(@Param("run") DailyRun run, @Param("repo") Repo repo);

    /** {@code repo}의 공개된 날 소개 행(날 함께), 최신순(W10 소개 이력). */
    default List<Introduction> findPublicByRepo(Repo repo) {
        return findByRepoAndRunStatus(repo, DailyRunRepository.PUBLIC_STATUS);
    }

    /** {@link #findPublicByRepo}가 쓴다. */
    @Query("select i from Introduction i join fetch i.run r where i.repo = :repo and r.status = :status"
            + " order by r.runDate desc")
    List<Introduction> findByRepoAndRunStatus(@Param("repo") Repo repo, @Param("status") DailyRunStatus status);
}
