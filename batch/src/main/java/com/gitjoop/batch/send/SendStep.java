package com.gitjoop.batch.send;

import java.util.concurrent.CancellationException;

public interface SendStep {

    Result run(long runId) throws CancellationException;

    record Result(int sent, int failed, int skipped) {}
}
