package com.gitjoop.core.repoimage;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

public interface RepoImageRepository extends JpaRepository<RepoImage, Long> {

    @Query(
            "select new com.gitjoop.core.repoimage.RepoImageRef(i.repoId, i.contentType, i.contentHash, i.width, i.height)"
                    + " from RepoImage i where i.repoId = :repoId and i.hidden = false")
    Optional<RepoImageRef> findVisibleRef(@Param("repoId") long repoId);

    @Query("select new com.gitjoop.core.repoimage.RepoImageState(i.repoId, i.hidden)"
            + " from RepoImage i where i.repoId in :repoIds")
    List<RepoImageState> findStatesIn(@Param("repoIds") Collection<Long> repoIds);

    @Query("select i.sourceUrl from RepoImage i where i.repoId = :repoId")
    Optional<String> findSourceUrl(@Param("repoId") long repoId);

    @Transactional
    @Modifying
    @Query("delete from RepoImage i where i.repoId = :repoId")
    int deleteByRepoId(@Param("repoId") long repoId);
}
