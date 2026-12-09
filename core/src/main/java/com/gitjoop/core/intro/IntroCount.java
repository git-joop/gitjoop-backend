package com.gitjoop.core.intro;

import java.math.BigDecimal;

public record IntroCount(
        long runId,
        IntroVolume finalVolume,
        IntroVolume volume,
        ShortReason shortReason,
        long count,
        BigDecimal costUsd) {

    public IntroVolume effectiveVolume() {
        return Introduction.effectiveVolume(finalVolume, volume);
    }
}
