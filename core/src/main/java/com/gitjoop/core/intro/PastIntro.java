package com.gitjoop.core.intro;

import java.time.LocalDate;
import org.jspecify.annotations.Nullable;

public record PastIntro(
        long repoId,
        LocalDate runDate,
        IntroVolume volume,
        @Nullable String hook) {}
