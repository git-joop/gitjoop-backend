package com.gitjoop.batch.collect;

import java.util.concurrent.CancellationException;

public interface CollectStep {

    enum Result {
        SUCCESS,
        FAILED
    }

    Result run(long runId) throws CancellationException;
}
