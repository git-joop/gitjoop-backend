package com.gitjoop.batch.describe;

import java.util.concurrent.CancellationException;
import org.jspecify.annotations.Nullable;

final class DescribeInterrupt {

    private DescribeInterrupt() {}

    static void check(@Nullable RuntimeException cause) {
        if (cause instanceof CancellationException cancelled) {
            throw cancelled;
        }
        if (Thread.currentThread().isInterrupted()) {
            CancellationException cancelled = new CancellationException("레포 설명 작업이 인터럽트되어 중단됨");
            if (cause != null) {
                cancelled.initCause(cause);
            }
            throw cancelled;
        }
    }
}
