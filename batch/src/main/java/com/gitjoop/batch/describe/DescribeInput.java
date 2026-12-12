package com.gitjoop.batch.describe;

import com.gitjoop.core.describe.RepoDescriptionContent;
import java.util.List;
import org.jspecify.annotations.Nullable;

record DescribeInput(
        String fullName,
        @Nullable String githubDescription,
        List<String> topics,
        @Nullable String language,
        @Nullable String licenseName,
        @Nullable String licenseSpdx,
        String readme,
        @Nullable RepoDescriptionContent current,
        @Nullable String readmeDiff) {

    DescribeInput {
        topics = List.copyOf(topics);
    }
}
