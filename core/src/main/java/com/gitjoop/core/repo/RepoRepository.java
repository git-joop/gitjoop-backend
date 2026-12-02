package com.gitjoop.core.repo;

import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface RepoRepository extends JpaRepository<Repo, Long> {

    Optional<Repo> findByFullName(String fullName);

    /**
     * 이름(owner/name)이 대소문자 구분 없이 같은 레포 하나(GitHub와 같게).
     *
     * <p>{@code uk_repository_full_name}은 대소문자를 구분하므로 대소문자만 다른 레포 행이 여러 개일 수 있다
     * (owner가 이름의 대소문자만 바꾼 경우). 이때 결과가 정해지도록 똑같은 이름 → 나중에 만든 행(바뀐 뒤의 이름) 순으로 고른다.
     */
    default Optional<Repo> findBestByFullNameIgnoreCase(String fullName) {
        return findAllByFullNameIgnoreCase(fullName, Limit.of(1)).stream().findFirst();
    }

    /** {@link #findBestByFullNameIgnoreCase}가 쓴다. */
    @Query("select r from Repo r where lower(r.fullName) = lower(:fullName)"
            + " order by case when r.fullName = :fullName then 0 else 1 end, r.id desc")
    List<Repo> findAllByFullNameIgnoreCase(@Param("fullName") String fullName, Limit limit);
}
