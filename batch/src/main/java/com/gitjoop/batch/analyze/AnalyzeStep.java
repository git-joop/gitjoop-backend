package com.gitjoop.batch.analyze;

public interface AnalyzeStep {

    /** @throws java.util.concurrent.CancellationException 인터럽트되면. 재시작 때 이 단계를 다시 부른다 */
    void run(long runId);

    default void run(long runId, boolean deadline) {
        run(runId);
    }
}
