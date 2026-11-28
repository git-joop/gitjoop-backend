package com.gitjoop.core.view;

import java.time.LocalDate;

/** url = /archive/{yyyy-MM-dd} */
public record ArchiveItemView(LocalDate date, String dateLabel, String url,
                              String headline, int totalCount, String countSummary) {}
