package com.gitjoop.core.view;

import java.util.List;
import java.util.regex.Pattern;
import org.jspecify.annotations.Nullable;

public record RepoCardView(
        CardKind kind,
        String fullName,
        String githubUrl,
        String anchorId,
        String detailUrl,
        @Nullable RepoLinkView repoLink,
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
        @Nullable String label,
        @Nullable String oneLiner,
        @Nullable String returnNote,
        @Nullable String easyExplanation,
        @Nullable String reason,
        @Nullable String evidenceText,
        @Nullable DetailView detailView) {

    private static final Pattern BLANK_LINE = Pattern.compile("\\n\\s*\\n");

    public String owner() {
        return fullName.substring(0, fullName.indexOf('/'));
    }

    public String name() {
        return fullName.substring(fullName.indexOf('/') + 1);
    }

    public boolean full() {
        return kind == CardKind.FULL;
    }

    public boolean returned() {
        return kind == CardKind.RETURN;
    }

    public boolean hasDetail() {
        return detailView != null;
    }

    public String contentsLabel() {
        return label == null ? fullName : label;
    }

    public List<String> easyParagraphs() {
        return paragraphs(easyExplanation);
    }

    public static List<String> paragraphs(@Nullable String easyExplanation) {
        if (easyExplanation == null) {
            return List.of();
        }
        return BLANK_LINE
                .splitAsStream(easyExplanation)
                .map(String::strip)
                .filter(paragraph -> !paragraph.isEmpty())
                .toList();
    }

    public boolean showOneLiner() {
        return oneLiner != null && easyExplanation == null;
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
        return "text-soft";
    }
}
