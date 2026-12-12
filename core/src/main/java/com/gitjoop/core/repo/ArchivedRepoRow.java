package com.gitjoop.core.repo;

import java.time.LocalDate;
import org.jspecify.annotations.Nullable;

public record ArchivedRepoRow(
        long repoId,
        String fullName,
        LocalDate lastIntroDate,
        @Nullable LocalDate infoDate,
        int infoFailStreak) {}
