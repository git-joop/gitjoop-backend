package com.gitjoop.core.intro;

import java.time.LocalDate;
import org.jspecify.annotations.Nullable;

public record PublicDaySummary(
        LocalDate runDate,
        long introCount,
        long newCount,
        @Nullable IntroVolume topNewFinalVolume,
        @Nullable IntroVolume topNewVolume,
        @Nullable String topNewHook,
        @Nullable String topNewOwner,
        @Nullable String topNewName,
        @Nullable String trendingFirstFullName) {

    public @Nullable IntroVolume topNewEffectiveVolume() {
        return topNewVolume == null ? null : Introduction.effectiveVolume(topNewFinalVolume, topNewVolume);
    }

    public @Nullable String topNewFullName() {
        return topNewOwner == null ? null : topNewOwner + "/" + topNewName;
    }
}
