package com.gitjoop.core.inquiry;

import java.time.Duration;
import java.util.Objects;
import java.util.concurrent.Executor;
import org.springframework.core.task.SimpleAsyncTaskExecutor;

public final class InquiryAlertExecutor implements AutoCloseable {

    public static final Duration TERMINATION_TIMEOUT = Duration.ofSeconds(10);

    private final Executor delegate;

    public InquiryAlertExecutor(Executor delegate) {
        this.delegate = Objects.requireNonNull(delegate, "delegate");
    }

    public static InquiryAlertExecutor virtualThreads() {
        return virtualThreads(TERMINATION_TIMEOUT);
    }

    static InquiryAlertExecutor virtualThreads(Duration terminationTimeout) {
        SimpleAsyncTaskExecutor executor = new SimpleAsyncTaskExecutor("inquiry-alert-");
        executor.setVirtualThreads(true);
        executor.setTaskTerminationTimeout(terminationTimeout.toMillis());
        return new InquiryAlertExecutor(executor);
    }

    public static InquiryAlertExecutor sync() {
        return new InquiryAlertExecutor(Runnable::run);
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
