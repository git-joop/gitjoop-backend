package com.gitjoop.core.repo;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ReleaseRepository extends JpaRepository<Release, Long> {

    Optional<Release> findByRepoAndTag(Repo repo, String tag);

    List<Release> findByRepoOrderByPublishedAtDesc(Repo repo);
}
