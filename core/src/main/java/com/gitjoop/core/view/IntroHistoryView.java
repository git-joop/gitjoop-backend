package com.gitjoop.core.view;

import java.time.LocalDate;

public record IntroHistoryView(LocalDate date, String shortDateLabel, String rankLabel,
                               String volumeLabel,   // "전체 소개" / "변화 소개" / "짧은 소개"
                               String url) {}        // /archive/{yyyy-MM-dd}#{anchorId}
