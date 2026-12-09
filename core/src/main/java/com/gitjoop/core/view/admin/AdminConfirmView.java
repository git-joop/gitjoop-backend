package com.gitjoop.core.view.admin;

import java.time.LocalDate;

public record AdminConfirmView(
        LocalDate date, String dateLabel, String dateValue, String actionUrl, String cancelUrl) {}
