package com.gitjoop.core.view;

import java.util.List;

/** {@code repo}: W10. */
public record RepoPageView(
        String fullName, String githubUrl,
        String totalStars, String ageLabel,       // 가장 최근 수집 값
        RepoCardView latestIntro,                 // 가장 최근 공개 전체 소개(kind = FULL), 없으면 null
        String latestIntroDateLabel,              // "11/20", 없으면 null
        List<IntroHistoryView> history) {}        // 최신순, 공개된 날(미리보기 포함)만
