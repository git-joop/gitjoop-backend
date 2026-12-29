package com.gitjoop.core.archive;

import com.gitjoop.core.repo.Repo;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import org.jspecify.annotations.Nullable;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

public interface RepoArchiveRepository extends Repository<Repo, Long> {

    String ARCHIVE_ROWS = "with pub as (select i.id, i.repo_id, r.run_date, coalesce(i.final_volume, i.volume) as vol,"
            + " i.one_liner, i.reason, i.hook"
            + " from introduction i join daily_run r on r.id = i.run_id where r.status = 'SENT'"
            + " and i.entry_kind in ('FIRST', 'RETURNED')),"
            + " last_intro as (select repo_id, max(run_date) as last_date from pub group by repo_id),"
            + " last_entry as (select distinct on (e.repo_id) e.repo_id, e.total_stars, e.language, e.description"
            + " from trending_entry e join trending_snapshot s on s.id = e.snapshot_id"
            + " join daily_run r on r.id = s.run_id where r.status = 'SENT'"
            + " and s.period = 'DAILY' order by e.repo_id, r.run_date desc, e.id desc),"
            + " last_full as (select distinct on (repo_id) repo_id, one_liner from pub where vol = 'FULL'"
            + " order by repo_id, run_date desc, id desc),"
            + " intro_log as (select repo_id,"
            + " string_agg(coalesce(reason, hook), chr(31) order by run_date desc, id desc) as lines"
            + " from pub group by repo_id),"
            + " archive_row as (select p.id, p.owner, p.name, p.full_name, l.last_date,"
            + " coalesce(p.stars, le.total_stars) as stars,"
            + " coalesce(p.language, le.language) as language,"
            + " coalesce(c.category, d.category) as category,"
            + " coalesce(c.summary, d.summary, lf.one_liner) as summary,"
            + " (select string_agg(x.v, chr(31) order by x.part, x.n, x.k) from ("
            + " select 0 as part, f.n, 0 as k, f.v"
            + " from jsonb_array_elements_text(d.features) with ordinality as f(v, n)"
            + " union all select 1, w.n, 0, w.v from jsonb_array_elements_text(d.what) with ordinality as w(v, n)"
            + " union all select 2, hp.n, 0, hp.v"
            + " from jsonb_array_elements_text(d.how -> 'paragraphs') with ordinality as hp(v, n)"
            + " union all select 3, fl.n, 0, fl.s ->> 'name' from jsonb_array_elements("
            + " case when jsonb_typeof(d.how -> 'flow') = 'array' then d.how -> 'flow' end)"
            + " with ordinality as fl(s, n)"
            + " union all select 3, fl.n, 1, fl.s ->> 'description' from jsonb_array_elements("
            + " case when jsonb_typeof(d.how -> 'flow') = 'array' then d.how -> 'flow' end)"
            + " with ordinality as fl(s, n)"
            + " union all select 4, wh.n, 0, wh.v from jsonb_array_elements_text(d.who) with ordinality as wh(v, n)"
            + ") x) as description,"
            + " (select string_agg(t.v, chr(31) order by t.n) from jsonb_array_elements_text("
            + " case when jsonb_typeof(p.topics) = 'array' then p.topics end) with ordinality as t(v, n)) as topics,"
            + " g.lines as intro_log,"
            + " coalesce(p.github_description, le.description) as github_description"
            + " from last_intro l join repository p on p.id = l.repo_id"
            + " left join repo_description d on d.repo_id = p.id and d.is_current"
            + " left join repo_correction c on c.repo_id = d.repo_id"
            + " left join last_full lf on lf.repo_id = p.id"
            + " left join last_entry le on le.repo_id = p.id"
            + " left join intro_log g on g.repo_id = p.id) ";

    char BODY_LEVEL = '4';

    String LEVEL = "case when a.full_name ilike q.p escape '\\' then '1'"
            + " when replace(replace(concat_ws(chr(10), a.summary, a.topics), '**', ''), '`', '')"
            + " ilike q.p escape '\\' then '2'"
            + " when replace(replace(concat_ws(chr(10), a.description, a.intro_log, a.github_description),"
            + " '**', ''), '`', '') ilike q.p escape '\\' then '3' else '" + BODY_LEVEL + "' end";

    @Query(
            value = ARCHIVE_ROWS
                    + "select a.id as \"id\", a.full_name as \"fullName\", a.last_date as \"lastDate\","
                    + " a.stars as \"stars\", a.language as \"language\", a.category as \"category\","
                    + " coalesce((select string_agg(" + LEVEL + ", '' order by q.n)"
                    + " from unnest(cast(:patterns as text[])) with ordinality as q(p, n)), '') as \"levels\""
                    + " from archive_row a",
            nativeQuery = true)
    List<ArchiveEntry> findArchiveEntries(@Param("patterns") String[] patterns);

    @Query(
            value = ARCHIVE_ROWS
                    + "select a.id as \"id\", a.owner as \"owner\", a.name as \"name\", a.full_name as \"fullName\","
                    + " a.last_date as \"lastDate\", a.stars as \"stars\", a.language as \"language\","
                    + " a.category as \"category\", a.summary as \"summary\","
                    + " a.description as \"description\", a.topics as \"topics\", a.intro_log as \"introLog\","
                    + " a.github_description as \"githubDescription\""
                    + " from archive_row a where a.id in (:ids)",
            nativeQuery = true)
    List<ArchiveDetail> findArchiveDetails(@Param("ids") Collection<Long> ids);

    @Query(
            value = "select distinct on (i.repo_id) i.repo_id as \"repoId\", r.run_date as \"runDate\","
                    + " i.easy_explanation as \"easyExplanation\", i.detail_doc as \"detailDoc\""
                    + " from introduction i join daily_run r on r.id = i.run_id where r.status = 'SENT'"
                    + " and i.entry_kind in ('FIRST', 'RETURNED')"
                    + " and coalesce(i.final_volume, i.volume) = 'FULL' and i.repo_id in (:ids)"
                    + " order by i.repo_id, r.run_date desc, i.id desc",
            nativeQuery = true)
    List<ArchiveBody> findArchiveBodies(@Param("ids") Collection<Long> ids);

    interface ArchiveBody {
        long getRepoId();

        LocalDate getRunDate();

        @Nullable String getEasyExplanation();

        @Nullable String getDetailDoc();
    }

    interface ArchiveEntry {
        long getId();

        String getFullName();

        LocalDate getLastDate();

        @Nullable Integer getStars();

        @Nullable String getLanguage();

        @Nullable String getCategory();

        String getLevels();
    }

    interface ArchiveDetail {
        long getId();

        String getOwner();

        String getName();

        String getFullName();

        LocalDate getLastDate();

        @Nullable Integer getStars();

        @Nullable String getLanguage();

        @Nullable String getCategory();

        @Nullable String getSummary();

        @Nullable String getDescription();

        @Nullable String getTopics();

        @Nullable String getIntroLog();

        @Nullable String getGithubDescription();
    }
}
