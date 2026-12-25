package com.gitjoop.core.view;

import java.util.List;
import org.jspecify.annotations.Nullable;

public record RepoPageView(
        String fullName,
        String owner,
        String name,
        String githubUrl,
        @Nullable RepoImageView image,
        @Nullable String headline,
        @Nullable String summary,
        @Nullable String language,
        @Nullable String languageTone,
        @Nullable String categoryLabel,
        List<String> topics,
        @Nullable RepoDescriptionView description,
        RepoInfoView info,
        List<DescriptionChangeView> changes,
        @Nullable IntroArticleView intro,
        List<IntroDayView> introDays,
        List<IntroLogView> log,
        List<SimilarRepoView> similar) {

    public boolean hasMeta() {
        return info.starsLabel() != null || language != null || categoryLabel != null || !topics.isEmpty();
    }

    public boolean hasAbout() {
        return description != null || intro != null;
    }

    public boolean hasIntroDays() {
        return !introDays.isEmpty();
    }
}
