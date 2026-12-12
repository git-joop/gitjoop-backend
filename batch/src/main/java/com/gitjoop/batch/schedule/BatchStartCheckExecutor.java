package com.gitjoop.batch.schedule;

import java.time.Duration;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class BatchStartCheckExecutor implements AutoCloseable {

    private static final Logger log = LoggerFactory.getLogger(BatchStartCheckExecutor.class);

    public static final String THREAD_NAME = "batch-start-check";

    public static final Duration TERMINATION_TIMEOUT = Duration.ofSeconds(5);

    private final @Nullable ExecutorService executor;

    private final Duration terminationTimeout;

    private BatchStartCheckExecutor(@Nullable ExecutorService executor, Duration terminationTimeout) {
        this.executor = executor;
        this.terminationTimeout = terminationTimeout;
    }

    public static BatchStartCheckExecutor platformThread() {
        return platformThread(TERMINATION_TIMEOUT);
    }

    static BatchStartCheckExecutor platformThread(Duration terminationTimeout) {
        return new BatchStartCheckExecutor(
                Executors.newSingleThreadExecutor(
                        Thread.ofPlatform().name(THREAD_NAME).factory()),
                terminationTimeout);
    }

    public static BatchStartCheckExecutor sync() {
        return new BatchStartCheckExecutor(null, Duration.ZERO);
    }

    void execute(Runnable task) {
        if (executor == null) {
            task.run();
        } else {
            executor.execute(task);
        }
    }

    @Override
    public void close() {
        if (executor == null || executor.isTerminated()) {
            return;
        }
        executor.shutdownNow();
        try {
            if (!executor.awaitTermination(terminationTimeout.toMillis(), TimeUnit.MILLISECONDS)) {
                log.warn("배치 시작 외부 연동 확인 스레드가 {} 안에 끝나지 않음", terminationTimeout);
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
