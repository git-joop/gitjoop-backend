package com.gitjoop.batch.collect;

public interface CollectStep {

    enum Result {
        SUCCESS,
        FAILED
    }

    /** @throws java.util.concurrent.CancellationException 인터럽트되면. 재시작 때 이 단계를 다시 부른다 */
    Result run(long runId);
}
