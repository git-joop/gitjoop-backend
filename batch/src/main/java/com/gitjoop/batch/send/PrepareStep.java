package com.gitjoop.batch.send;

/**
 * 5단계 메일 준비 (02-architecture.md §2.3). 구현은 BE-013.
 * 최종 분량 확정, preview 값 고정, 제목·미리보기 문구 확정. {@code daily_run.status}는 바꾸지 않는다(BE-012).
 */
public interface PrepareStep {

    void run(long runId);
}
