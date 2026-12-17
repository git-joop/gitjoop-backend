package com.gitjoop.core.view;

import org.jspecify.annotations.Nullable;

public record HomeRepoView(
        int rank,
        boolean lead,
        String rankLabel,
        String mole,
        String moleAlt,
        String title,
        String detailUrl,
        String owner,
        String name,
        String githubUrl,
        @Nullable String language,
        @Nullable String languageTone,
        @Nullable String totalStars,
        @Nullable String todayStars) {

    public boolean hasMeta() {
        return language != null || totalStars != null || todayStars != null;
    }
}
