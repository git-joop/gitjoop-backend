package com.gitjoop.batch.select;

/** 2단계 선별 (02-architecture.md §2.3, §2.6). 구현은 BE-003, BE-015. */
public interface SelectStep {

    enum Result {
        /** 소개 행을 만들었거나 이미 있음. 첫 성공 수집한 날도 같다 (기준선 없음, #41) */
        SELECTED
    }

    /** 같은 날 다시 실행해도 소개 행이 늘지 않아야 한다. */
    Result run(long runId);
}
