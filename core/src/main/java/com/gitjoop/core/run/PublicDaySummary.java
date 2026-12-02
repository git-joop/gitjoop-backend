package com.gitjoop.core.run;

import com.gitjoop.core.intro.IntroVolume;
import com.gitjoop.core.intro.Introduction;
import java.time.LocalDate;

/**
 * 아카이브 목록(W8) 한 줄을 만들 값만 모은 집계 결과 ({@link DailyRunRepository#findPublicDaySummaries}).
 * 제목·미리보기 문구는 digest 조립과 같은 함수로 이 값에서 만든다. {@code daily_run}의 저장값은 읽지 않는다(gitjoop-docs#23).
 *
 * @param introCount         그날 소개 행 수
 * @param firstFinalVolume   1위({@code rank = 1}) 소개 행의 최종 분량, 1위 소개 행이 없거나 아직 없으면 null
 * @param firstVolume        1위 소개 행의 현재 분량, 1위 소개 행이 없으면 null
 * @param firstHook          1위 소개 행의 hook, 없으면 null
 * @param firstOwner         1위 소개 행 레포의 owner, 1위 소개 행이 없으면 null
 * @param firstName          1위 소개 행 레포의 name, 1위 소개 행이 없으면 null
 * @param trendingFirstFullName 그날 Trending 1위 레포 이름, 수집 값이 없으면 null
 */
public record PublicDaySummary(
        LocalDate runDate,
        long introCount,
        IntroVolume firstFinalVolume,
        IntroVolume firstVolume,
        String firstHook,
        String firstOwner,
        String firstName,
        String trendingFirstFullName) {

    /** 1위 소개 행의 분량(최종 분량, 없으면 현재 분량). 1위 소개 행이 없으면 null. */
    public IntroVolume firstEffectiveVolume() {
        return Introduction.effectiveVolume(firstFinalVolume, firstVolume);
    }

    /** 1위 소개 행 레포 이름(owner/name). 1위 소개 행이 없으면 null. */
    public String firstFullName() {
        return firstOwner == null ? null : firstOwner + "/" + firstName;
    }
}
