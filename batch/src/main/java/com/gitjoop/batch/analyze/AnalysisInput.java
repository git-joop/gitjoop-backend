package com.gitjoop.batch.analyze;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

public record AnalysisInput(
        String fullName,
        LocalDate runDate,
        int rank,
        Integer previousRank,
        String description,
        String language,
        Integer todayStars,
        Integer totalStars,
        Instant githubCreatedAt,
        String readme,
        boolean hasPreviousDetail,
        String readmeDiff,
        String changelogAdded,
        List<ReleaseNote> releases) {

    public AnalysisInput {
        releases = List.copyOf(releases);
    }

    public record ReleaseNote(String tag, String name, Instant publishedAt, String body) {}
}
