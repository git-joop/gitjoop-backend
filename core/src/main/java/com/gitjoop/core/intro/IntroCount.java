package com.gitjoop.core.intro;

import java.math.BigDecimal;

/**
 * 하루치 소개 행을 (분량, 최종 분량, 짧은 소개 사유)로 묶은 개수·비용 합 ({@link IntroductionRepository#countByRunIds},
 * 관리 페이지 A1, F-035). 화면에 쓰는 분량은 {@link #effectiveVolume()}이다.
 *
 * @param costUsd 묶음의 {@code cost_usd} 합. 비용이 있는 행이 없으면 null
 */
public record IntroCount(
        long runId,
        IntroVolume finalVolume,
        IntroVolume volume,
        ShortReason shortReason,
        long count,
        BigDecimal costUsd) {

    /** 최종 분량, 없으면 현재 분량 ({@link Introduction#effectiveVolume(IntroVolume, IntroVolume)}). */
    public IntroVolume effectiveVolume() {
        return Introduction.effectiveVolume(finalVolume, volume);
    }
}
