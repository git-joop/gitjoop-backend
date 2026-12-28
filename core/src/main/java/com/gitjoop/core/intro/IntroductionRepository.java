package com.gitjoop.core.intro;

import com.gitjoop.core.repo.ArchivedRepoRow;
import com.gitjoop.core.repo.Repo;
import com.gitjoop.core.run.DailyRun;
import com.gitjoop.core.run.DailyRunRepository;
import com.gitjoop.core.run.DailyRunStatus;
import jakarta.persistence.LockModeType;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface IntroductionRepository extends JpaRepository<Introduction, Long> {

    List<EntryKind> NEW_ENTRY_KINDS = List.of(EntryKind.FIRST, EntryKind.RETURNED);

    @Query("select i from Introduction i join fetch i.repo where i.run = :run order by i.rank")
    List<Introduction> findByRunOrderByRankAsc(@Param("run") DailyRun run);

    @Query("select i from Introduction i join fetch i.repo"
            + " where i.run = :run and i.analysisStatus = :status order by i.rank")
    List<Introduction> findOfRunByAnalysisStatus(@Param("run") DailyRun run, @Param("status") AnalysisStatus status);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select i from Introduction i where i.run.id = :runId and i.analysisStatus = :status order by i.rank")
    List<Introduction> findForUpdateOfRunByAnalysisStatus(
            @Param("runId") long runId, @Param("status") AnalysisStatus status);

    @Query("select new com.gitjoop.core.intro.IntroCount(i.run.id, i.entryKind, i.finalVolume, i.volume,"
            + " i.shortReason, count(i), sum(i.costUsd)) from Introduction i where i.run.id in :runIds"
            + " group by i.run.id, i.entryKind, i.finalVolume, i.volume, i.shortReason")
    List<IntroCount> countByRunIds(@Param("runIds") Collection<Long> runIds);

    boolean existsByRun(DailyRun run);

    default List<LastIntroDate> findLastPublicIntroDates(Collection<Long> repoIds, LocalDate before) {
        return findLastIntroDates(repoIds, before, DailyRunRepository.PUBLIC_STATUS, NEW_ENTRY_KINDS);
    }

    @Query("select new com.gitjoop.core.intro.LastIntroDate(i.repo.id, max(i.run.runDate)) from Introduction i"
            + " where i.repo.id in :repoIds and i.run.status = :status and i.run.runDate < :before"
            + " and i.entryKind in :kinds group by i.repo.id")
    List<LastIntroDate> findLastIntroDates(
            @Param("repoIds") Collection<Long> repoIds,
            @Param("before") LocalDate before,
            @Param("status") DailyRunStatus status,
            @Param("kinds") Collection<EntryKind> kinds);

    default List<PastIntro> findPublicPastIntrosNewestFirst(Collection<Long> repoIds, LocalDate before) {
        return findPastIntrosNewestFirst(repoIds, before, DailyRunRepository.PUBLIC_STATUS, NEW_ENTRY_KINDS);
    }

    @Query("select new com.gitjoop.core.intro.PastIntro(i.repo.id, i.run.runDate,"
            + " coalesce(i.finalVolume, i.volume), i.hook) from Introduction i"
            + " where i.repo.id in :repoIds and i.run.status = :status and i.run.runDate < :before"
            + " and i.entryKind in :kinds order by i.run.runDate desc")
    List<PastIntro> findPastIntrosNewestFirst(
            @Param("repoIds") Collection<Long> repoIds,
            @Param("before") LocalDate before,
            @Param("status") DailyRunStatus status,
            @Param("kinds") Collection<EntryKind> kinds);

    default List<ArchivedRepoRow> findArchivedRows(String nameContains, Limit limit) {
        return findRowsByStatusAndKinds(DailyRunRepository.PUBLIC_STATUS, NEW_ENTRY_KINDS, nameContains, limit);
    }

    @Query("select new com.gitjoop.core.repo.ArchivedRepoRow(r.id, r.fullName, max(i.run.runDate), r.infoDate,"
            + " r.infoFailStreak) from Introduction i join i.repo r where i.run.status = :status"
            + " and i.entryKind in :kinds and locate(lower(:part), lower(r.fullName)) > 0"
            + " group by r.id, r.fullName, r.infoDate, r.infoFailStreak"
            + " order by max(i.run.runDate) desc, r.id")
    List<ArchivedRepoRow> findRowsByStatusAndKinds(
            @Param("status") DailyRunStatus status,
            @Param("kinds") Collection<EntryKind> kinds,
            @Param("part") String nameContains,
            Limit limit);

    default List<Repo> findArchivedRepos() {
        return findReposByStatusAndKinds(DailyRunRepository.PUBLIC_STATUS, NEW_ENTRY_KINDS);
    }

    @Query("select r from Repo r where exists (select 1 from Introduction i"
            + " where i.repo = r and i.run.status = :status and i.entryKind in :kinds) order by r.id")
    List<Repo> findReposByStatusAndKinds(
            @Param("status") DailyRunStatus status, @Param("kinds") Collection<EntryKind> kinds);

    @Query("select i from Introduction i join fetch i.repo where i.run = :run and i.repo = :repo order by i.rank")
    List<Introduction> findOfRunForRepo(@Param("run") DailyRun run, @Param("repo") Repo repo);

    default List<Introduction> findPublicByRepo(Repo repo) {
        return findByRepoAndRunStatus(repo, DailyRunRepository.PUBLIC_STATUS, List.of(EntryKind.values()));
    }

    default List<Introduction> findPublicNewEntriesByRepo(Repo repo) {
        return findByRepoAndRunStatus(repo, DailyRunRepository.PUBLIC_STATUS, NEW_ENTRY_KINDS);
    }

    @Query("select i from Introduction i join fetch i.run r where i.repo = :repo and r.status = :status"
            + " and i.entryKind in :kinds order by r.runDate desc")
    List<Introduction> findByRepoAndRunStatus(
            @Param("repo") Repo repo,
            @Param("status") DailyRunStatus status,
            @Param("kinds") Collection<EntryKind> kinds);

    default List<PublicHook> findPublicHooksNewestFirst(Collection<Long> repoIds, LocalDate until) {
        return findHooksNewestFirst(
                repoIds, until, DailyRunRepository.PUBLIC_STATUS, List.of(IntroVolume.FULL, IntroVolume.RETURN));
    }

    @Query("select new com.gitjoop.core.intro.PublicHook(i.repo.id, i.hook) from Introduction i"
            + " where i.repo.id in :repoIds and i.run.status = :status and i.run.runDate <= :until"
            + " and coalesce(i.finalVolume, i.volume) in :volumes and i.hook is not null"
            + " order by i.run.runDate desc")
    List<PublicHook> findHooksNewestFirst(
            @Param("repoIds") Collection<Long> repoIds,
            @Param("until") LocalDate until,
            @Param("status") DailyRunStatus status,
            @Param("volumes") Collection<IntroVolume> volumes);

    default List<PublicDaySummary> findPublicDaySummaries(LocalDate from, LocalDate to) {
        return findDaySummariesByStatus(DailyRunRepository.PUBLIC_STATUS, NEW_ENTRY_KINDS, from, to);
    }

    @Query("""
            select new com.gitjoop.core.intro.PublicDaySummary(
                r.runDate,
                (select count(i) from Introduction i where i.run = r),
                (select count(i) from Introduction i where i.run = r and i.entryKind in :kinds),
                f.finalVolume, f.volume, f.hook, fr.owner, fr.name,
                (select e.repo.fullName from TrendingEntry e where e.snapshot.run = r and e.rank = 1
                    and e.snapshot.period = com.gitjoop.core.trending.TrendingPeriod.DAILY))
            from DailyRun r
                left join Introduction f on f.run = r and f.id =
                    (select min(i1.id) from Introduction i1 where i1.run = r and i1.entryKind in :kinds
                        and i1.rank = (select min(i2.rank) from Introduction i2
                            where i2.run = r and i2.entryKind in :kinds))
                left join f.repo fr
            where r.status = :status and r.runDate between :from and :to
            order by r.runDate desc
            """)
    List<PublicDaySummary> findDaySummariesByStatus(
            @Param("status") DailyRunStatus status,
            @Param("kinds") Collection<EntryKind> kinds,
            @Param("from") LocalDate from,
            @Param("to") LocalDate to);

    default Optional<DailyRun> findLatestPublicRunWithNewEntries() {
        return findLatestRunsWithKinds(DailyRunRepository.PUBLIC_STATUS, NEW_ENTRY_KINDS, Limit.of(1)).stream()
                .findFirst();
    }

    @Query("select r from DailyRun r where r.status = :status and exists (select 1 from Introduction i"
            + " where i.run = r and i.entryKind in :kinds) order by r.runDate desc")
    List<DailyRun> findLatestRunsWithKinds(
            @Param("status") DailyRunStatus status, @Param("kinds") Collection<EntryKind> kinds, Limit limit);
}
