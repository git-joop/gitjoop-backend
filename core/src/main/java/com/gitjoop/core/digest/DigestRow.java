package com.gitjoop.core.digest;

import com.gitjoop.core.intro.EntryKind;
import com.gitjoop.core.intro.IntroVolume;
import java.time.Instant;
import java.time.LocalDate;
import org.jspecify.annotations.Nullable;

public record DigestRow(
        long repoId,
        String owner,
        String name,
        int rank,
        @Nullable Integer previousRank,
        IntroVolume volume,
        EntryKind entryKind,
        LocalDate streakStartDate,
        @Nullable Integer returnCount,
        @Nullable LocalDate lastIntroDate,
        @Nullable String newReleaseTag,
        @Nullable String hook,
        @Nullable String label,
        @Nullable String oneLiner,
        @Nullable String easyExplanation,
        @Nullable String reason,
        @Nullable String evidenceText,
        @Nullable String detail,
        @Nullable String detailDoc,
        @Nullable String language,
        @Nullable Integer todayStars,
        @Nullable Integer totalStars,
        @Nullable Instant githubCreatedAt) {

    public String fullName() {
        return owner + "/" + name;
    }

    public boolean newEntry() {
        return entryKind != EntryKind.STAYING;
    }
}
