package com.gitjoop.core.view;

import org.jspecify.annotations.Nullable;

public record StayLineView(
        String fullName,
        String githubUrl,
        String anchorId,
        String detailUrl,
        @Nullable RepoLinkView repoLink,
        int rank,
        String rankLabel,
        String dayLabel,
        @Nullable String rankMove,
        @Nullable String releaseLabel,
        @Nullable String title) {}
