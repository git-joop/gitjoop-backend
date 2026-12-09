package com.gitjoop.core.repo;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ReleaseRepository extends JpaRepository<Release, Long> {

    Optional<Release> findByRepoAndTag(Repo repo, String tag);

    @Query("select r from Release r where r.repo = :repo and r.publishedAt > :since and r.publishedAt <= :until"
            + " order by r.publishedAt desc")
    List<Release> findPublishedBetween(
            @Param("repo") Repo repo, @Param("since") Instant since, @Param("until") Instant until);

    @Query("select r from Release r where r.repo = :repo and r.publishedAt <= :until order by r.publishedAt desc")
    List<Release> findPublishedUntil(@Param("repo") Repo repo, @Param("until") Instant until, Limit limit);

    @Query("select new com.gitjoop.core.repo.ReleaseDate(r.repo.id, r.tag, r.publishedAt) from Release r"
            + " where r.repo.id in :repoIds and r.tag in :tags")
    List<ReleaseDate> findReleaseDates(
            @Param("repoIds") Collection<Long> repoIds, @Param("tags") Collection<String> tags);
}
