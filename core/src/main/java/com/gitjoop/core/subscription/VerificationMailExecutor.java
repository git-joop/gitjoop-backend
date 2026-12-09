package com.gitjoop.core.subscription;

import java.time.Duration;
import java.util.Objects;
import java.util.concurrent.Executor;
import org.springframework.core.task.SimpleAsyncTaskExecutor;

public final class VerificationMailExecutor implements AutoCloseable {

    public static final Duration TERMINATION_TIMEOUT = Duration.ofSeconds(10);

    private final Executor delegate;

    public VerificationMailExecutor(Executor delegate) {
        this.delegate = Objects.requireNonNull(delegate, "delegate");
    }

    public static VerificationMailExecutor virtualThreads() {
        return virtualThreads(TERMINATION_TIMEOUT);
    }

    static VerificationMailExecutor virtualThreads(Duration terminationTimeout) {
        SimpleAsyncTaskExecutor executor = new SimpleAsyncTaskExecutor("verification-mail-");
        executor.setVirtualThreads(true);
        executor.setTaskTerminationTimeout(terminationTimeout.toMillis());
        return new VerificationMailExecutor(executor);
    }

    public static VerificationMailExecutor sync() {
        return new VerificationMailExecutor(Runnable::run);
    }

    void execute(Runnable task) {
        delegate.execute(task);
    }

    @Override
    public void close() throws Exception {
        if (delegate instanceof AutoCloseable closeable) {
            closeable.close();
        }
    }
}
