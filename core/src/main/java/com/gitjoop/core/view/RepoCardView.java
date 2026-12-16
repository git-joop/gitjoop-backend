package com.gitjoop.core.view;

import org.jspecify.annotations.Nullable;

public record RepoCardView(
        CardKind kind,
        String fullName,
        String githubUrl,
        String anchorId,
        String detailUrl,
        String repoPageUrl,
        int rank,
        String rankLabel,
        @Nullable String rankChange,
        @Nullable RankTrend trend,
        @Nullable MoleFace face,
        @Nullable String entryTag,
        @Nullable String todayStars,
        @Nullable String totalStars,
        @Nullable String ageLabel,
        @Nullable String hook,
        @Nullable String oneLiner,
        @Nullable String returnNote,
        @Nullable String easyExplanation,
        @Nullable String reason,
        @Nullable String evidenceText,
        @Nullable String detail,
        @Nullable DetailView detailView) {

    public boolean full() {
        return kind == CardKind.FULL;
    }

    public boolean returned() {
        return kind == CardKind.RETURN;
    }

    public boolean hasDetail() {
        return detailView != null || detail != null;
    }

    public boolean lead() {
        return rank == 1;
    }

    public @Nullable String trendClass() {
        if (trend == null) {
            return null;
        }
        return switch (trend) {
            case UP -> "rank-change--up";
            case DOWN -> "rank-change--down";
            case SAME -> "rank-change--same";
        };
    }

    public String trendToken() {
        if (trend == RankTrend.UP) {
            return "up";
        }
        if (trend == RankTrend.DOWN) {
            return "down";
        }
        return "text-muted";
    }
}
