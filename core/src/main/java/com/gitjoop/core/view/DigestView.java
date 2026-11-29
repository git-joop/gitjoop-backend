package com.gitjoop.core.view;

import java.time.LocalDate;
import java.util.List;

/** {@code digest}: 그날 메일 내용 (메일, W1, W9). 05-tickets.md §3. */
public record DigestView(
        LocalDate date,
        String dateLabel,             // "11월 25일 (수)"
        String shortDateLabel,        // "11/25"
        boolean preview,              // 미리보기 메일 띠 (메일에서만 씀)
        String subject,               // "[깃줍] 11/25 오늘 주운 레포 10개" (F-031)
        String preheader,             // 1위 hook 또는 "오늘의 1위: owner/name" (F-031). W8 headline
        int totalCount,               // 실린 레포 수 = top10.size() (짧은 소개 포함)
        List<RepoCardView> top10,      // 그날 소개 행 전부, 순위순. FULL 카드와 SHORT 한 줄이 순위대로 섞임
        String archiveUrl,            // {base}/archive
        String pageUrl) {             // {base}/archive/{yyyy-MM-dd}
}
