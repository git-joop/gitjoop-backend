package com.gitjoop.core.run;

/**
 * 하루 배치 상태 (02-architecture.md §2.3 그림의 이름).
 * 웹은 {@link #SENT}인 날만 보여준다 (미리보기 포함, §1.3).
 */
public enum DailyRunStatus {
    COLLECTING,
    COLLECT_FAILED,
    MISSED,
    BASELINE,
    SELECTING,
    FETCHING_DETAIL,
    ANALYZING,
    READY,
    SENDING,
    SENT,
    SEND_MISSED
}
