package com.gitjoop.core.view.digest;

import com.gitjoop.core.intro.IntroVolume;
import java.time.Instant;

/**
 * 하루치 소개 행 1개를 조립에 필요한 값만 모은 것. 엔티티를 조립 함수 밖으로 내보내지 않기 위해 둔다.
 *
 * @param volume         최종 분량 (final_volume, 아직 없으면 현재 분량)
 * @param todayStars     그날 Trending 값, 모르면 null
 * @param totalStars     그날 Trending 값, 모르면 null
 * @param releaseTag     변화 소개의 새 릴리스 태그, 없으면 null
 * @param evidenceText   서버가 만든 근거 문구, 없으면 null
 */
public record DigestRow(
        String owner,
        String name,
        int rank,
        Integer previousRank,
        boolean top10,
        boolean newEntry,
        boolean reentry,
        int top10StreakDays,
        IntroVolume volume,
        String hook,
        String oneLiner,
        String easyExplanation,
        String reason,
        String evidenceText,
        String detail,
        String changeSummary,
        Integer todayStars,
        Integer totalStars,
        Instant githubCreatedAt,
        String releaseTag) {

    public String fullName() {
        return owner + "/" + name;
    }

    /** 신규 진입 또는 재등장. */
    public boolean newRepo() {
        return newEntry || reentry;
    }
}
