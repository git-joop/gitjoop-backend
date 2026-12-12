package com.gitjoop.batch.detail;

import java.time.Instant;
import org.jspecify.annotations.Nullable;

public record GitHubRepoInfo(
        String fullName,
        String description,
        Instant createdAt,
        int stargazersCount,
        @Nullable String nodeId) {

    public GitHubRepoInfo(String fullName, String description, Instant createdAt, int stargazersCount) {
        this(fullName, description, createdAt, stargazersCount, null);
    }
}
