package com.gitjoop.core.view;

public record RepoCardView(
        CardKind kind,
        String fullName,
        String githubUrl,
        String anchorId,
        String detailUrl,
        String repoPageUrl,
        int rank,
        String rankLabel,
        String rankChange,
        RankTrend trend,
        MoleFace face,
        String todayStars,
        String totalStars,
        String ageLabel,
        String hook,
        String oneLiner,
        String easyExplanation,
        String reason,
        String evidenceText,
        String detail) {

    public boolean full() {
        return kind == CardKind.FULL;
    }

    public boolean lead() {
        return rank == 1;
    }

    public String trendClass() {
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
