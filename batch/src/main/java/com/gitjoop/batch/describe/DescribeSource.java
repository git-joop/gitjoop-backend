package com.gitjoop.batch.describe;

import com.gitjoop.core.repo.Repo;
import com.gitjoop.core.repo.RepoDetailSnapshot;
import java.util.List;
import java.util.Objects;
import org.jspecify.annotations.Nullable;

record DescribeSource(
        long snapshotId,
        String fullName,
        @Nullable String githubDescription,
        List<String> topics,
        @Nullable String language,
        @Nullable String licenseName,
        @Nullable String licenseSpdx,
        String readme) {

    static DescribeSource of(RepoDetailSnapshot snapshot) {
        Repo repo = snapshot.getRepo();
        return new DescribeSource(
                Objects.requireNonNull(snapshot.getId()),
                repo.getFullName(),
                repo.getGithubDescription(),
                repo.getTopics(),
                repo.getLanguage(),
                repo.getLicenseName(),
                repo.getLicenseSpdx(),
                Objects.requireNonNullElse(snapshot.getReadme(), ""));
    }
}
