package com.gitjoop.batch.detail;

/** 3단계 상세 수집·변화 계산 (02-architecture.md §2.3). 구현은 BE-004. */
public interface DetailStep {

    void run(long runId);
}
