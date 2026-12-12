package com.gitjoop.core.view;

import java.util.List;
import org.jspecify.annotations.Nullable;

public record RepoPageView(
        String fullName,
        String githubUrl,
        @Nullable String totalStars,
        @Nullable String ageLabel,
        @Nullable RepoCardView latestIntro,
        @Nullable String latestIntroDateLabel,
        List<IntroHistoryView> history) {}
