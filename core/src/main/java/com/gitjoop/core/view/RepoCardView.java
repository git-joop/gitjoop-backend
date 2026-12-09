package com.gitjoop.core.view;

/** 레포 카드 1장. 값이 없으면 null (05-tickets.md §3). */
public record RepoCardView(
        CardKind kind, // 최종 분량: 전체 소개 → FULL, 짧은 소개 → SHORT
        String fullName, // "owner/name"
        String githubUrl, // https://github.com/owner/name
        String anchorId, // "owner--name"
        String detailUrl, // {base}/archive/{yyyy-MM-dd}#{anchorId}
        String repoPageUrl, // /repos/{owner}/{name}
        int rank,
        String rankLabel, // "3위"
        String rankChange, // "▲3" "▼2" "–". 직전 순위가 없으면 null (04 §5.2)
        RankTrend trend, // rankChange가 null이면 null
        String todayStars, // "+1,234"
        String totalStars, // "5,678" / "45.2k"
        String ageLabel, // "생긴 지 6일" / "3개월 차" / "4년 차". 모르면 null
        String hook, // FULL만
        String oneLiner, // FULL만
        String easyExplanation, // FULL만, 웹 전용
        String reason, // FULL만, null이면 블록 숨김
        String evidenceText, // "v2.0.0 릴리스 (11/24), README 업데이트". reason 없으면 null. 웹 전용
        String detail) { // FULL만, 웹 전용

    public boolean full() {
        return kind == CardKind.FULL;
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
