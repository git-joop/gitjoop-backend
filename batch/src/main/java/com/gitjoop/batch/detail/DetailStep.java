package com.gitjoop.batch.detail;

import java.util.concurrent.CancellationException;

public interface DetailStep {

    void run(long runId) throws CancellationException;
}
