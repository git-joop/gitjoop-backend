package com.gitjoop.core.repo;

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
}
