package com.gitjoop.core.view.admin;

import java.time.LocalDate;
import org.jspecify.annotations.Nullable;

public record AdminAnalysisInputView(
        LocalDate date,
        String dateLabel,
        String fullName,
        String backUrl,
        @Nullable String systemPrompt,
        @Nullable String userPrompt) {

    public boolean hasPrompt() {
        return systemPrompt != null || userPrompt != null;
    }
}
