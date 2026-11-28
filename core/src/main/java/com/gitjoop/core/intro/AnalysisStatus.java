package com.gitjoop.core.intro;

/** 레포별 AI 분석 상태 (02-architecture.md §2.4: 대기 중인 레포만 호출). */
public enum AnalysisStatus {
    /** 짧은 소개라 AI를 부르지 않음 */
    NOT_REQUIRED,
    /** AI 분석 대기 */
    PENDING,
    /** 응답 저장 끝 */
    DONE,
    /** 호출 실패·응답을 읽을 수 없음 (F-024) */
    FAILED,
    /** 07:50 마감으로 취소 (F-025) */
    DEADLINE_PASSED,
    /** 하루 비용 한도로 호출 안 함 (F-032) */
    COST_LIMIT
}
