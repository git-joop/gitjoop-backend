package com.gitjoop.core.view;

import java.time.LocalDate;

public record IntroHistoryView(
        LocalDate date, String shortDateLabel, String rankLabel, String volumeLabel, String url) {}
