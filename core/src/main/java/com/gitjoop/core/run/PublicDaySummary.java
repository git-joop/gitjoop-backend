package com.gitjoop.core.run;

import com.gitjoop.core.intro.IntroVolume;
import com.gitjoop.core.intro.Introduction;
import java.time.LocalDate;
import org.jspecify.annotations.Nullable;

public record PublicDaySummary(
        LocalDate runDate,
        long introCount,
        @Nullable IntroVolume firstFinalVolume,
        @Nullable IntroVolume firstVolume,
        @Nullable String firstHook,
        @Nullable String firstOwner,
        @Nullable String firstName,
        @Nullable String trendingFirstFullName) {

    public @Nullable IntroVolume firstEffectiveVolume() {
        return firstVolume == null ? null : Introduction.effectiveVolume(firstFinalVolume, firstVolume);
    }

    public @Nullable String firstFullName() {
        return firstOwner == null ? null : firstOwner + "/" + firstName;
    }
}
