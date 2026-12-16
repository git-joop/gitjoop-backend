package com.gitjoop.batch.analyze;

import com.gitjoop.core.describe.RepoDescriptionContent;
import java.time.LocalDate;
import java.util.List;
import org.jspecify.annotations.Nullable;

public record ReturnInput(
        String fullName,
        LocalDate runDate,
        int rank,
        @Nullable Integer todayStars,
        @Nullable Integer totalStars,
        LocalDate lastIntroDate,
        @Nullable RepoDescriptionContent description,
        @Nullable String oneLiner,
        @Nullable String readmeDiff,
        @Nullable String changelogAdded,
        List<AnalysisInput.ReleaseNote> releases) {

    public ReturnInput {
        releases = List.copyOf(releases);
    }
}
