package com.gitjoop.core.view;

import java.time.LocalDate;
import java.util.List;

public record DigestView(
        LocalDate date,
        String dateLabel,
        String shortDateLabel,
        boolean preview,
        String subject,
        String preheader,
        int totalCount,
        List<RepoCardView> top10,
        String archiveUrl,
        String pageUrl) {

    public boolean empty() {
        return totalCount == 0;
    }
}
