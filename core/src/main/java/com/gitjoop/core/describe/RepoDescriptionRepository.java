package com.gitjoop.core.describe;

import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface RepoDescriptionRepository extends JpaRepository<RepoDescription, Long> {

    String LAST_PUBLIC_INTRO = "with last_intro as (select distinct on (i.repo_id) i.repo_id, r.run_date, i.rank"
            + " from introduction i join daily_run r on r.id = i.run_id where r.status = 'SENT'"
            + " order by i.repo_id, r.run_date desc, i.rank) ";

    @Query("select d from RepoDescription d where d.repoId = :repoId and d.current = true")
    Optional<RepoDescription> findCurrent(@Param("repoId") long repoId);

    List<RepoDescription> findByRepoIdOrderByIdDesc(long repoId);

    @Query("select d from RepoDescription d where d.repoId in :repoIds and d.current = true")
    List<RepoDescription> findCurrentIn(@Param("repoIds") Collection<Long> repoIds);

    @Query(
            value = LAST_PUBLIC_INTRO + "select l.repo_id from last_intro l where l.run_date >= :since"
                    + " and not exists (select 1 from repo_description d where d.repo_id = l.repo_id and d.is_current)"
                    + " order by l.run_date desc, l.rank, l.repo_id",
            nativeQuery = true)
    List<Long> findRepoIdsToCreate(@Param("since") LocalDate since);

    @Query(
            value = "select i.repo_id from introduction i join daily_run r on r.id = i.run_id"
                    + " where r.run_date = :today and r.status = 'SENT'"
                    + " and exists (select 1 from repo_description d where d.repo_id = i.repo_id and d.is_current)"
                    + " order by i.rank, i.repo_id",
            nativeQuery = true)
    List<Long> findRepoIdsToJudge(@Param("today") LocalDate today);

    @Query(
            value = LAST_PUBLIC_INTRO
                    + ", latest_call as (select distinct on (c.repo_id) c.id, c.repo_id, c.status, c.call_date"
                    + " from repo_description_call c where c.kind <> 'ADMIN' order by c.repo_id, c.id desc)"
                    + " select c.repo_id from latest_call c left join last_intro l on l.repo_id = c.repo_id"
                    + " where c.status in ('FAILED', 'SKIPPED_COST') and c.call_date < :today"
                    + " and not exists (select 1 from repo_description_call a where a.repo_id = c.repo_id"
                    + " and a.kind = 'ADMIN' and a.status = 'OK' and a.id > c.id)"
                    + " order by l.run_date desc nulls last, l.rank, c.repo_id",
            nativeQuery = true)
    List<Long> findRepoIdsToRetry(@Param("today") LocalDate today);
}
