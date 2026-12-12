package com.gitjoop.core.archive;

import com.gitjoop.core.repo.Repo;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.jspecify.annotations.Nullable;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

public interface RepoPageRepository extends Repository<Repo, Long> {

    @Query(
            value = "select distinct i.run_id from introduction i where i.previous_rank is not null"
                    + " and i.run_id in (select p.run_id from introduction p join daily_run r on r.id = p.run_id"
                    + " where p.repo_id = :repoId and r.status = 'SENT')",
            nativeQuery = true)
    List<Long> findPublicRunIdsWithPreviousRank(@Param("repoId") long repoId);

    @Query(
            value = "select e.total_stars as \"totalStars\", r.run_date as \"runDate\", e.language as \"language\""
                    + " from trending_entry e join trending_snapshot s on s.id = e.snapshot_id"
                    + " join daily_run r on r.id = s.run_id where e.repo_id = :repoId and r.status = 'SENT'"
                    + " order by r.run_date desc, e.id desc limit 1",
            nativeQuery = true)
    Optional<LastEntry> findLastPublicEntry(@Param("repoId") long repoId);

    @Query(
            value = "with pub as (select i.repo_id, max(r.run_date) as last_date from introduction i"
                    + " join daily_run r on r.id = i.run_id where r.status = 'SENT' group by i.repo_id),"
                    + " last_entry as (select distinct on (e.repo_id) e.repo_id, e.language"
                    + " from trending_entry e join trending_snapshot s on s.id = e.snapshot_id"
                    + " join daily_run r on r.id = s.run_id where r.status = 'SENT'"
                    + " order by e.repo_id, r.run_date desc, e.id desc),"
                    + " candidate as (select p.id, p.owner, p.name, p.full_name, u.last_date, d.category,"
                    + " coalesce(p.language, le.language) as language,"
                    + " (select count(*) from jsonb_array_elements_text("
                    + " case when jsonb_typeof(p.topics) = 'array' then p.topics end) as t(v)"
                    + " where t.v = any(cast(:topics as text[]))) as overlap"
                    + " from pub u join repository p on p.id = u.repo_id"
                    + " left join repo_description d on d.repo_id = p.id and d.is_current"
                    + " left join last_entry le on le.repo_id = p.id where p.id <> :repoId),"
                    + " ranked as (select c.*, case when c.category = :category then 1 when c.overlap > 0 then 2"
                    + " when c.language <> '' and lower(c.language) = lower(:language) then 3 end as tier"
                    + " from candidate c)"
                    + " select k.owner as \"owner\", k.name as \"name\", k.full_name as \"fullName\" from ranked k"
                    + " where k.tier is not null"
                    + " order by k.tier, k.overlap desc, k.last_date desc, k.full_name, k.id limit 3",
            nativeQuery = true)
    List<SimilarRepo> findSimilar(
            @Param("repoId") long repoId,
            @Param("category") String category,
            @Param("topics") String[] topics,
            @Param("language") String language);

    interface LastEntry {
        int getTotalStars();

        LocalDate getRunDate();

        @Nullable String getLanguage();
    }

    interface SimilarRepo {
        String getOwner();

        String getName();

        String getFullName();
    }
}
