package com.gitjoop.core.view.digest;

import com.gitjoop.core.intro.IntroVolume;
import java.time.Instant;

/**
 * 하루치 소개 행 1개를 조립에 필요한 값만 모은 것. 엔티티를 조립 함수 밖으로 내보내지 않기 위해 둔다.
 *
 * @param previousRank   직전 성공 수집의 순위, 없으면 null (02-architecture.md §4.2)
 * @param volume         최종 분량 (final_volume, 아직 없으면 현재 분량)
 * @param evidenceText   서버가 만든 근거 문구, 없으면 null
 * @param todayStars     그날 Trending 값, 모르면 null
 * @param totalStars     그날 Trending 값, 모르면 null
 */
public record DigestRow(
        String owner,
        String name,
        int rank,
        Integer previousRank,
        IntroVolume volume,
        String hook,
        String oneLiner,
        String easyExplanation,
        String reason,
        String evidenceText,
        String detail,
        Integer todayStars,
        Integer totalStars,
        Instant githubCreatedAt) {

    public String fullName() {
        return owner + "/" + name;
    }
}
