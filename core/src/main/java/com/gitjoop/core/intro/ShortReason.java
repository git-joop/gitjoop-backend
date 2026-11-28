package com.gitjoop.core.intro;

/** 전체·변화 소개 대상이 짧은 소개로 바뀐 사유. */
public enum ShortReason {
    /** 새 레포가 아닌 탑10 전체 소개 상한 15개 (DEC-9, F-020) */
    CAP_EXCEEDED,
    /** GitHub 상세 수집 실패, README 없음 포함 (F-024) */
    DETAIL_FAILED,
    /** AI 호출 실패·응답을 읽을 수 없음 (F-024) */
    AI_FAILED,
    /** 07:50 마감 (F-025) */
    DEADLINE_PASSED,
    /** 하루 비용 한도 (F-032) */
    COST_LIMIT
}
