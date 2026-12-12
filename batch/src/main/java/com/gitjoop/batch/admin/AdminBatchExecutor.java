package com.gitjoop.batch.admin;

import java.time.Duration;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class AdminBatchExecutor implements AutoCloseable {

    private static final Logger log = LoggerFactory.getLogger(AdminBatchExecutor.class);

    public static final String THREAD_NAME = "admin-batch";

    public static final Duration TERMINATION_TIMEOUT = Duration.ofSeconds(30);

    private final @Nullable ExecutorService executor;

    private final Duration terminationTimeout;

    private AdminBatchExecutor(@Nullable ExecutorService executor, Duration terminationTimeout) {
        this.executor = executor;
        this.terminationTimeout = terminationTimeout;
    }

    public static AdminBatchExecutor platformThread() {
        return platformThread(TERMINATION_TIMEOUT);
    }

    static AdminBatchExecutor platformThread(Duration terminationTimeout) {
        return new AdminBatchExecutor(
                Executors.newSingleThreadExecutor(
                        Thread.ofPlatform().name(THREAD_NAME).factory()),
                terminationTimeout);
    }

    public static AdminBatchExecutor sync() {
        return new AdminBatchExecutor(null, Duration.ZERO);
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
                log.warn("관리 배치 실행 스레드가 {} 안에 끝나지 않음", terminationTimeout);
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
