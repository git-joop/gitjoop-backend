package com.gitjoop.core.repo;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface RepoDetailDocumentRepository extends JpaRepository<RepoDetailDocument, Long> {

    List<RepoDetailDocument> findBySnapshotOrderByPositionAsc(RepoDetailSnapshot snapshot);
}
