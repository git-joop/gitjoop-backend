package com.gitjoop.core.view;

import java.util.List;

public record RepoPageView(
        String fullName,
        String githubUrl,
        String totalStars,
        String ageLabel,
        RepoCardView latestIntro,
        String latestIntroDateLabel,
        List<IntroHistoryView> history) {}
