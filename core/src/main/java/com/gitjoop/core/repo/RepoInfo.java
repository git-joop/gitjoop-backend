package com.gitjoop.core.repo;

import java.util.List;
import org.jspecify.annotations.Nullable;

public record RepoInfo(
        int stars,
        @Nullable String licenseSpdx,
        @Nullable String licenseName,
        List<String> topics,
        @Nullable String language,
        @Nullable String description) {

    public RepoInfo {
        topics = List.copyOf(topics);
    }
}
