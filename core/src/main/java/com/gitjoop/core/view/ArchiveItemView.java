package com.gitjoop.core.view;

import java.time.LocalDate;
import org.jspecify.annotations.Nullable;

public record ArchiveItemView(
        LocalDate date,
        String dateLabel,
        String url,
        @Nullable String headline,
        String countLabel,
        int totalCount) {}
