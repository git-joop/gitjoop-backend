package com.gitjoop.core.view;

import org.jspecify.annotations.Nullable;

public record RepoInfoView(
        @Nullable String starsLabel,
        @Nullable String starsAsOfLabel,
        @Nullable String language,
        @Nullable String licenseLabel,
        String firstIntroLabel,
        @Nullable String descriptionDateLabel) {}
