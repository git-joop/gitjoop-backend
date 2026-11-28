package com.gitjoop.batch.send;

/** 6단계 발송 (02-architecture.md §2.3, §2.4). 구현은 BE-013. 한 사람에게 최대 1번. */
public interface SendStep {

    void run(long runId);
}
