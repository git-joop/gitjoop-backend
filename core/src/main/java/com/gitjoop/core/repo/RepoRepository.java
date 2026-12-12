package com.gitjoop.core.repo;

import com.gitjoop.core.run.DailyRunRepository;
import com.gitjoop.core.run.DailyRunStatus;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface RepoRepository extends JpaRepository<Repo, Long> {

    Optional<Repo> findByFullName(String fullName);

    default Optional<Repo> findBestByFullNameIgnoreCase(String fullName) {
        return findAllByFullNameIgnoreCase(fullName, Limit.of(1)).stream().findFirst();
    }

    @Query("select r from Repo r where lower(r.fullName) = lower(:fullName)"
            + " order by case when r.fullName = :fullName then 0 else 1 end, r.id desc")
    List<Repo> findAllByFullNameIgnoreCase(@Param("fullName") String fullName, Limit limit);

    default List<Repo> findArchived() {
        return findIntroducedOnStatus(DailyRunRepository.PUBLIC_STATUS);
    }

    @Query("select r from Repo r where exists (select 1 from Introduction i"
            + " where i.repo = r and i.run.status = :status) order by r.id")
    List<Repo> findIntroducedOnStatus(@Param("status") DailyRunStatus status);

    default List<ArchivedRepoRow> findArchivedRows(String nameContains, Limit limit) {
        return findIntroducedRowsOnStatus(DailyRunRepository.PUBLIC_STATUS, nameContains, limit);
    }

    @Query("select new com.gitjoop.core.repo.ArchivedRepoRow(r.id, r.fullName, max(i.run.runDate), r.infoDate,"
            + " r.infoFailStreak) from Introduction i join i.repo r where i.run.status = :status"
            + " and locate(lower(:part), lower(r.fullName)) > 0"
            + " group by r.id, r.fullName, r.infoDate, r.infoFailStreak"
            + " order by max(i.run.runDate) desc, r.id")
    List<ArchivedRepoRow> findIntroducedRowsOnStatus(
            @Param("status") DailyRunStatus status, @Param("part") String nameContains, Limit limit);
}
