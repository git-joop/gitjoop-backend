package com.gitjoop.core.repo;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ReleaseRepository extends JpaRepository<Release, Long> {

    Optional<Release> findByRepoAndTag(Repo repo, String tag);

    List<Release> findByRepoOrderByPublishedAtDesc(Repo repo);

    /**
     * 근거 문구용 릴리스 발행일: {@code repoIds}의 레포 중 태그가 {@code tags}에 있는 릴리스의 (레포, 태그, 발행일)만.
     * 본문은 읽지 않는다. 두 목록 모두 비어 있지 않아야 한다.
     */
    @Query("select new com.gitjoop.core.repo.ReleaseDate(r.repo.id, r.tag, r.publishedAt) from Release r"
            + " where r.repo.id in :repoIds and r.tag in :tags")
    List<ReleaseDate> findReleaseDates(@Param("repoIds") Collection<Long> repoIds,
                                       @Param("tags") Collection<String> tags);
}
