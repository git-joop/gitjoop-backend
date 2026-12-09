package com.gitjoop.core.view.admin;

import java.time.LocalDate;

public record AdminAnalysisInputView(
        LocalDate date, String dateLabel, String fullName, String backUrl, String systemPrompt, String userPrompt) {

    public boolean hasPrompt() {
        return systemPrompt != null || userPrompt != null;
    }
}
