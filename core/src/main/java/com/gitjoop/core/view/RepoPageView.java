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

    private static final int RECENT_INTRO_DAYS = 5;

    public boolean hasMeta() {
        return info.starsLabel() != null || language != null || categoryLabel != null || !topics.isEmpty();
    }

    public boolean hasAbout() {
        return description != null || intro != null;
    }

    public boolean hasIntroDays() {
        return !introDays.isEmpty();
    }

    public List<IntroDayView> recentIntroDays() {
        return introDays.stream().limit(RECENT_INTRO_DAYS).toList();
    }

    public List<IntroDayView> olderIntroDays() {
        return introDays.stream().skip(RECENT_INTRO_DAYS).toList();
    }

    public boolean olderIntroDaysOpen() {
        return olderIntroDays().stream().anyMatch(IntroDayView::current);
    }
}
