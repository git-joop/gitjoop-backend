package com.gitjoop.core.view.admin;

public record AdminDayNumbersView(
        String dateLabel,
        String active,
        String joined,
        String left,
        String sendFailures,
        String emptySearches,
        String introCost,
        String describeCost,
        String totalCost) {}
