package com.gitjoop.core.view.admin;

import java.time.LocalDate;
import java.util.List;
import org.jspecify.annotations.Nullable;

public record AdminRunRowView(
        LocalDate date,
        String dateLabel,
        String url,
        @Nullable String status,
        String statusLabel,
        boolean running,
        String collectSummary,
        int fullCount,
        int shortCount,
        @Nullable String shortReasons,
        String aiCost,
        String sendSummary,
        boolean preview,
        List<String> alerts) {}
