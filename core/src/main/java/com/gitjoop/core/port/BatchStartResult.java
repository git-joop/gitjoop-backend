package com.gitjoop.core.port;

/** {@link AdminBatchPort#startDailyBatch} 결과 (02-architecture.md §6.5 "실행"). */
public enum BatchStartResult {
    /** 날짜를 잡고 관리 실행 스레드에 맡겼다. */
    STARTED,
    /** 이 날짜를 이미 다른 실행(정기 배치·관리 실행·다시 분석)이 잡고 있다. */
    ALREADY_RUNNING,
    /** 다른 날짜의 관리 실행이 돌고 있다(관리 실행은 앱 전체에서 한 번에 하나). */
    OTHER_DATE_RUNNING,
    /** 그날 행이 {@code SENT}·{@code SENDING}이다. */
    ALREADY_SENT,
    /** 오늘(KST) 이후 날짜다. */
    FUTURE_DATE
}
