package com.gitjoop.core.view;

import java.time.LocalDate;
import java.util.List;

/** {@code digest}: 그날 메일 내용 (메일, W1, W9). 05-tickets.md §3. */
public record DigestView(
        LocalDate date,
        String dateLabel,             // "11월 25일 (수)"
        String shortDateLabel,        // "11/25"
        boolean preview,              // 미리보기 메일 띠 (메일에서만 씀)
        String subject,               // "[깃줍] 11/25 오늘 주운 레포 12개" (F-031)
        String preheader,             // 1위 hook 또는 "오늘의 1위: owner/name" (F-031). W8 headline
        int totalCount,               // ② + ③ + ④
        int top10Count, int newCount, int stayingCount, // newCount는 ③ 한 줄 레포 포함
        String countSummary,          // "탑10 6 · 새로 등장 4 · 계속 머무는 2" (0인 섹션은 뺌)
        List<RepoCardView> top10,      // ② FULL·CHANGE, 그리고 탑10 안 새 레포의 SHORT 한 줄. 순위순
        List<RepoCardView> newRepos,   // ③ 탑10 밖 새 레포 FULL. 순위순
        List<RepoCardView> unanalyzed, // ③ 탑10 밖 새 레포 UNANALYZED 한 줄. 순위순
        List<RepoCardView> staying,    // ④ 새 레포가 아닌 탑10 SHORT. 순위순
        String archiveUrl,            // {base}/archive
        String pageUrl) {             // {base}/archive/{yyyy-MM-dd}
}
