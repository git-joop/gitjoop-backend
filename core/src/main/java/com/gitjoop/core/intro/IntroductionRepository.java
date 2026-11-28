package com.gitjoop.core.intro;

import com.gitjoop.core.repo.Repo;
import com.gitjoop.core.run.DailyRun;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface IntroductionRepository extends JpaRepository<Introduction, Long> {

    Optional<Introduction> findByRunAndRepo(DailyRun run, Repo repo);

    List<Introduction> findByRunOrderByRankAsc(DailyRun run);
}
