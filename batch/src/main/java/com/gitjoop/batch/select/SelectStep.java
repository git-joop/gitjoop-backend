package com.gitjoop.batch.select;

/** 2단계 선별 (02-architecture.md §2.3). 구현은 BE-003. */
public interface SelectStep {

    enum Result {
        /** 서비스의 첫 성공 수집: 소개 행을 만들지 않음 (F-017) */
        BASELINE,
        SELECTED
    }

    /** 같은 날 다시 실행해도 소개 행이 늘지 않아야 한다. */
    Result run(long runId);
}
