package com.gitjoop.core.view.digest;

import com.gitjoop.core.intro.IntroVolume;
import java.time.Instant;
import org.jspecify.annotations.Nullable;

public record DigestRow(
        String owner,
        String name,
        int rank,
        @Nullable Integer previousRank,
        IntroVolume volume,
        @Nullable String hook,
        @Nullable String oneLiner,
        @Nullable String easyExplanation,
        @Nullable String reason,
        @Nullable String evidenceText,
        @Nullable String detail,
        @Nullable Integer todayStars,
        @Nullable Integer totalStars,
        @Nullable Instant githubCreatedAt) {

    public String fullName() {
        return owner + "/" + name;
    }
}
