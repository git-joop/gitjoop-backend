package com.gitjoop.core.view;

import java.time.LocalDate;

public record ArchiveItemView(LocalDate date, String dateLabel, String url, String headline, int totalCount) {}
