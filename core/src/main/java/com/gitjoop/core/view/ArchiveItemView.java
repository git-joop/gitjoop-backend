package com.gitjoop.core.view;

import java.time.LocalDate;
import org.jspecify.annotations.Nullable;

public record ArchiveItemView(
        LocalDate date,
        String dateLabel,
        String url,
        String dayLabel,
        String weekdayLabel,
        boolean latest,
        @Nullable String headline,
        String countLabel,
        boolean hasNew) {}
