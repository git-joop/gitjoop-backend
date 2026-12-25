package com.gitjoop.batch.repoinfo;

import com.gitjoop.core.repo.RepoInfo;
import org.jspecify.annotations.Nullable;

public record FetchedRepoInfo(
        String nodeId,
        RepoInfo info,
        boolean usesCustomOpenGraphImage,
        @Nullable String openGraphImageUrl,
        @Nullable FetchedDailyStat dailyStat) {}
