package com.gitjoop.batch.admin;

import java.time.Duration;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * 관리 페이지 배치 실행 전용 실행기 (02-architecture.md §6.5 "배치 실행", F-037).
 *
 * <p>기본 빈은 플랫폼 스레드 1개(이름 {@value #THREAD_NAME})이고({@link AdminBatchExecutorConfiguration}), 테스트는
 * {@link #sync()}를 {@code @Primary} 빈으로 넣어 부른 스레드에서 바로 실행한다({@code VerificationMailExecutor}와 같은 방식).
 * {@link java.util.concurrent.Executor}를 직접 빈으로 두지 않는 이유는 Spring Boot의 기본 {@code applicationTaskExecutor}를
 * 밀어내지 않기 위해서다.
 *
 * <p>앱이 닫힐 때({@link #close()}) 실행 스레드를 인터럽트하고 최대 {@link #TERMINATION_TIMEOUT}(30초) 기다린다. 단계는
 * {@link java.util.concurrent.CancellationException}으로 끝나고 그날 상태는 진행 중이던 단계 그대로 남는다(§2.3 단계 도중 중단).
 */
public final class AdminBatchExecutor implements AutoCloseable {

    private static final Logger log = LoggerFactory.getLogger(AdminBatchExecutor.class);

    /** 실행 스레드 이름. */
    public static final String THREAD_NAME = "admin-batch";

    /** 앱 종료 때 인터럽트한 실행 스레드가 끝나기를 기다리는 최대 시간. */
    public static final Duration TERMINATION_TIMEOUT = Duration.ofSeconds(30);

    /** {@code null}이면 부른 스레드에서 바로 실행한다({@link #sync()}). */
    private final ExecutorService executor;

    private final Duration terminationTimeout;

    private AdminBatchExecutor(ExecutorService executor, Duration terminationTimeout) {
        this.executor = executor;
        this.terminationTimeout = terminationTimeout;
    }

    /** 플랫폼 스레드 1개(이름 {@value #THREAD_NAME}). 기본 빈. */
    public static AdminBatchExecutor platformThread() {
        return platformThread(TERMINATION_TIMEOUT);
    }

    static AdminBatchExecutor platformThread(Duration terminationTimeout) {
        return new AdminBatchExecutor(
                Executors.newSingleThreadExecutor(
                        Thread.ofPlatform().name(THREAD_NAME).factory()),
                terminationTimeout);
    }

    /** 부른 스레드에서 바로 실행한다. 테스트용. */
    public static AdminBatchExecutor sync() {
        return new AdminBatchExecutor(null, Duration.ZERO);
    }

    /**
     * 작업을 맡긴다.
     *
     * @throws java.util.concurrent.RejectedExecutionException 닫힌 뒤
     */
    void execute(Runnable task) {
        if (executor == null) {
            task.run();
        } else {
            executor.execute(task);
        }
    }

    /**
     * 새 작업을 받지 않고, 실행 스레드를 인터럽트한 뒤 끝나기를 종료 대기 시간까지 기다린다. 여러 번 불러도 된다.
     * {@link #sync()}는 아무것도 하지 않는다.
     */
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
