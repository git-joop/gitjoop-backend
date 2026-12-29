package com.gitjoop.core.intro;

import org.jspecify.annotations.Nullable;

public record IntroCount(
        long runId,
        EntryKind entryKind,
        @Nullable IntroVolume finalVolume,
        IntroVolume volume,
        @Nullable ShortReason shortReason,
        long count) {

    public IntroVolume effectiveVolume() {
        return Introduction.effectiveVolume(finalVolume, volume);
    }
}
