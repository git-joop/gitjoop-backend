package com.gitjoop.batch.detail;

import com.gitjoop.core.log.LogSafe;
import com.gitjoop.core.repo.RepoDocumentKind;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

final class RepoDocFetcher {

    static final int MAX_DOCS = 5;
    static final int MAX_PER_KIND = 2;
    static final int MAX_ATTEMPTS = 8;

    private static final Logger log = LoggerFactory.getLogger(RepoDocFetcher.class);

    private final GitHubClient gitHub;

    RepoDocFetcher(GitHubClient gitHub) {
        this.gitHub = gitHub;
    }

    List<FetchedRepoDoc> fetch(String owner, String name, String readme) {
        List<FetchedRepoDoc> docs = new ArrayList<>();
        try {
            List<RepoFile> files = gitHub.fetchFiles(owner, name);
            fetchInto(docs, owner, name, RepoDocSelector.select(files, readme, owner, name));
        } catch (RuntimeException e) {
            if (Thread.currentThread().isInterrupted()) {
                throw e;
            }
            log.warn("레포 문서를 받지 못함 ({}/{}): {}, 받은 문서 {}개", owner, name, LogSafe.describe(e), docs.size());
        }
        return List.copyOf(docs);
    }

    private void fetchInto(List<FetchedRepoDoc> docs, String owner, String name, List<RepoDocCandidate> candidates) {
        Map<RepoDocumentKind, Deque<RepoDocCandidate>> byKind = new EnumMap<>(RepoDocumentKind.class);
        for (RepoDocCandidate candidate : candidates) {
            byKind.computeIfAbsent(candidate.kind(), kind -> new ArrayDeque<>()).add(candidate);
        }
        int attempts = 0;
        for (int round = 0; round < MAX_PER_KIND; round++) {
            for (Deque<RepoDocCandidate> waiting : byKind.values()) {
                boolean received = false;
                while (!received && !waiting.isEmpty()) {
                    if (docs.size() == MAX_DOCS || attempts == MAX_ATTEMPTS) {
                        return;
                    }
                    RepoDocCandidate candidate = waiting.remove();
                    attempts++;
                    Optional<String> content = gitHub.fetchDocument(owner, name, candidate.path())
                            .filter(text -> RepoDocSelector.isUseful(candidate, text));
                    if (content.isPresent()) {
                        docs.add(new FetchedRepoDoc(candidate.kind(), candidate.path(), content.get()));
                        received = true;
                    }
                }
            }
        }
    }
}
