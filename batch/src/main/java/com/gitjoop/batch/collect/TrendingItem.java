package com.gitjoop.batch.collect;

import org.jspecify.annotations.Nullable;

public record TrendingItem(
        Integer rank,
        @Nullable String fullName,
        @Nullable String description,
        @Nullable String language,
        @Nullable Integer totalStars,
        @Nullable Integer todayStars) {}
