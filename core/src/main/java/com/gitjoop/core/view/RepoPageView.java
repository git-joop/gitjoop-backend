package com.gitjoop.core.view;

import java.util.List;
import org.jspecify.annotations.Nullable;

public record RepoPageView(
        String fullName,
        String owner,
        String name,
        String githubUrl,
        TileView tile,
        @Nullable RepoImageView image,
        @Nullable String summary,
        @Nullable String language,
        @Nullable String categoryLabel,
        List<String> topics,
        @Nullable RepoDescriptionView description,
        RepoInfoView info,
        List<DescriptionChangeView> changes,
        @Nullable LatestDetailView latestDetail,
        List<IntroLogView> log,
        List<SimilarRepoView> similar) {

    public boolean hasMeta() {
        return language != null || categoryLabel != null || !topics.isEmpty();
    }
}
