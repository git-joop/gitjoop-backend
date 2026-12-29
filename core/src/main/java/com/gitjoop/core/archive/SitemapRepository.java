package com.gitjoop.core.archive;

import com.gitjoop.core.repo.Repo;
import java.time.LocalDate;
import java.util.List;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;

public interface SitemapRepository extends Repository<Repo, Long> {

    @Query(
            value = "select p.full_name as \"fullName\", max(r.run_date) as \"lastDate\""
                    + " from introduction i join daily_run r on r.id = i.run_id"
                    + " join repository p on p.id = i.repo_id where r.status = 'SENT'"
                    + " and i.entry_kind in ('FIRST', 'RETURNED') group by p.id, p.full_name",
            nativeQuery = true)
    List<SitemapRepo> findArchiveRepos();

    interface SitemapRepo {
        String getFullName();

        LocalDate getLastDate();
    }
}
