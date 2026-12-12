package com.gitjoop.core.view;

import java.util.Comparator;
import java.util.List;

public record HomePreviewView(String dateLabel, String pageUrl, List<RepoCardView> top3) {

    public static HomePreviewView from(DigestView digest) {
        List<RepoCardView> top3 = digest.top10().stream()
                .filter(card -> card.rank() >= 1 && card.rank() <= 3)
                .sorted(Comparator.comparingInt(RepoCardView::rank))
                .limit(3)
                .toList();
        return new HomePreviewView(digest.dateLabel(), digest.pageUrl(), top3);
    }
}
