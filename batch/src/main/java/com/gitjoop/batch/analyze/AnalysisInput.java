package com.gitjoop.batch.analyze;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import org.jspecify.annotations.Nullable;

public record AnalysisInput(
        String fullName,
        LocalDate runDate,
        int rank,
        @Nullable Integer previousRank,
        @Nullable String description,
        @Nullable String language,
        @Nullable Integer todayStars,
        @Nullable Integer totalStars,
        @Nullable Instant githubCreatedAt,
        @Nullable String readme,
        boolean hasPreviousDetail,
        @Nullable String readmeDiff,
        @Nullable String changelogAdded,
        List<ReleaseNote> releases) {

    public AnalysisInput {
        releases = List.copyOf(releases);
    }

    public record ReleaseNote(String tag, String name, Instant publishedAt, String body) {}
}
