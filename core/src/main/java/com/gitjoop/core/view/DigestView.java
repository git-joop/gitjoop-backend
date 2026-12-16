package com.gitjoop.core.view;

import java.time.LocalDate;
import java.util.List;
import org.jspecify.annotations.Nullable;

public record DigestView(
        LocalDate date,
        String dateLabel,
        String shortDateLabel,
        boolean preview,
        String subject,
        @Nullable String preheader,
        int newCount,
        String countLabel,
        List<RepoCardView> newRepos,
        List<StayLineView> stayRepos,
        @Nullable MoleFace emptyHandedFace,
        String archiveUrl,
        String pageUrl,
        int totalCount,
        List<RepoCardView> top10) {

    public boolean empty() {
        return newRepos.isEmpty() && stayRepos.isEmpty();
    }

    public boolean hasNew() {
        return !newRepos.isEmpty();
    }

    public boolean hasStay() {
        return !stayRepos.isEmpty();
    }
}
