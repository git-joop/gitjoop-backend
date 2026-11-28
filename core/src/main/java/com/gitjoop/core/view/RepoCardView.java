package com.gitjoop.core.view;

import java.util.List;

/** 레포 카드 1장. 값이 없으면 null, 목록은 빈 목록 (05-tickets.md §3). */
public record RepoCardView(
        CardKind kind,
        String fullName,              // "owner/name"
        String githubUrl,             // https://github.com/owner/name
        String anchorId,              // "owner--name"
        String detailUrl,             // {base}/archive/{yyyy-MM-dd}#{anchorId}
        String repoPageUrl,           // /repos/{owner}/{name}
        int rank,
        String rankLabel,             // "3위"
        String rankChange,            // "▲3" "▼2" "–" "첫 등장" "다시 등장"
        RankTrend trend,
        List<BadgeView> badges,       // 탑10 → 신규/재등장 순서
        String todayStars,            // "+1,234"
        String totalStars,            // "5,678" / "45.2k"
        String ageLabel,              // "생긴 지 6일" / "3개월 차" / "4년 차". 모르면 null
        String streakLabel,           // "3일 연속 탑10" / "오늘 처음 탑10". 탑10 아니면 null
        String releaseLabel,          // "새 릴리스 v2.1.0". CHANGE만
        String hook,                  // FULL만
        String oneLiner,              // FULL만
        String easyExplanation,       // FULL만, 웹 전용
        String reason,                // FULL만, null이면 블록 숨김
        String evidenceText,          // "v2.0.0 릴리스 (11/24), README 업데이트". reason 없으면 null. 웹 전용
        String detail,                // FULL만, 웹 전용
        String changeSummary) {       // CHANGE만
}
