package com.gitjoop.batch.analyze;

import com.gitjoop.batch.detail.ChangelogEntries;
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
        List<RepoDoc> docs,
        boolean hasPreviousDetail,
        @Nullable String readmeDiff,
        @Nullable String changelogAdded,
        List<ChangelogEntries.Entry> recentChangelog,
        List<ReleaseNote> releases) {

    public AnalysisInput {
        docs = List.copyOf(docs);
        recentChangelog = List.copyOf(recentChangelog);
        releases = List.copyOf(releases);
    }

    public record RepoDoc(String path, String content) {}

    public record ReleaseNote(String tag, String name, Instant publishedAt, String body) {}
}
