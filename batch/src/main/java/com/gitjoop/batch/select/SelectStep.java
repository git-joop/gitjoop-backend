package com.gitjoop.batch.select;

public interface SelectStep {

    enum Result {
        SELECTED
    }

    Result run(long runId);
}
