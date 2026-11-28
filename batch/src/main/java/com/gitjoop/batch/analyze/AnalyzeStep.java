package com.gitjoop.batch.analyze;

/** 4단계 AI 분석 (02-architecture.md §2.3). 구현은 BE-005. 07:50 마감·하루 비용 한도를 지킨다. */
public interface AnalyzeStep {

    void run(long runId);
}
