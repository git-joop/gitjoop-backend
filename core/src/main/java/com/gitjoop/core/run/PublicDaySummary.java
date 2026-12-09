package com.gitjoop.core.run;

import com.gitjoop.core.intro.IntroVolume;
import com.gitjoop.core.intro.Introduction;
import java.time.LocalDate;

public record PublicDaySummary(
        LocalDate runDate,
        long introCount,
        IntroVolume firstFinalVolume,
        IntroVolume firstVolume,
        String firstHook,
        String firstOwner,
        String firstName,
        String trendingFirstFullName) {

    public IntroVolume firstEffectiveVolume() {
        return Introduction.effectiveVolume(firstFinalVolume, firstVolume);
    }

    public String firstFullName() {
        return firstOwner == null ? null : firstOwner + "/" + firstName;
    }
}
