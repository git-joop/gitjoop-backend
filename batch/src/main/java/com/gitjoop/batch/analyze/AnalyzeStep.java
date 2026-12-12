package com.gitjoop.batch.analyze;

import java.util.concurrent.CancellationException;

public interface AnalyzeStep {

    void run(long runId) throws CancellationException;

    default void run(long runId, boolean deadline) {
        run(runId);
    }
}
