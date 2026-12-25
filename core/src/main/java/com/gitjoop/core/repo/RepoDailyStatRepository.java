package com.gitjoop.core.repo;

import java.time.LocalDate;
import org.springframework.data.jpa.repository.JpaRepository;

public interface RepoDailyStatRepository extends JpaRepository<RepoDailyStat, Long> {

    boolean existsByRepoIdAndStatDate(long repoId, LocalDate statDate);
}
