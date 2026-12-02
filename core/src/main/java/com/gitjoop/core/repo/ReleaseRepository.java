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

    /** {@code repo}의 릴리스 중 {@code since} 초과 ~ {@code until} 이하에 발행된 것, 최신순(새 릴리스, F-022). */
    @Query("select r from Release r where r.repo = :repo and r.publishedAt > :since and r.publishedAt <= :until"
            + " order by r.publishedAt desc")
    List<Release> findPublishedBetween(@Param("repo") Repo repo, @Param("since") Instant since,
                                       @Param("until") Instant until);

    /** {@code repo}의 릴리스 중 {@code until} 이하에 발행된 것, 최신순으로 {@code limit}개(직전 기록이 없을 때, F-022). */
    @Query("select r from Release r where r.repo = :repo and r.publishedAt <= :until order by r.publishedAt desc")
    List<Release> findPublishedUntil(@Param("repo") Repo repo, @Param("until") Instant until, Limit limit);

    /**
     * 근거 문구용 릴리스 발행일: {@code repoIds}의 레포 중 태그가 {@code tags}에 있는 릴리스의 (레포, 태그, 발행일)만.
     * 본문은 읽지 않는다. 두 목록 모두 비어 있지 않아야 한다.
     */
    @Query("select new com.gitjoop.core.repo.ReleaseDate(r.repo.id, r.tag, r.publishedAt) from Release r"
            + " where r.repo.id in :repoIds and r.tag in :tags")
    List<ReleaseDate> findReleaseDates(@Param("repoIds") Collection<Long> repoIds,
                                       @Param("tags") Collection<String> tags);
}
