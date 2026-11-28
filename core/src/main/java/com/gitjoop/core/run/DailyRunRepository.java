package com.gitjoop.core.run;

import java.time.LocalDate;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface DailyRunRepository extends JpaRepository<DailyRun, Long> {

    Optional<DailyRun> findByRunDate(LocalDate runDate);
}
