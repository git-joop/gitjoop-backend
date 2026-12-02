package com.gitjoop.core.subscription;

import java.time.Duration;
import java.util.Objects;
import java.util.concurrent.Executor;
import org.springframework.core.task.SimpleAsyncTaskExecutor;

/**
 * 인증 메일을 보내는 실행기 (02-architecture.md §4.4, BE-014).
 *
 * <p>구독 신청은 DB 커밋 뒤 인증 메일 발송을 이 실행기에 맡기고 기다리지 않는다. 기본 빈은 가상 스레드로
 * 비동기 실행하고({@link VerificationMailExecutorConfiguration}), 테스트는 {@link #sync()}를
 * {@code @Primary} 빈으로 넣어 신청 직후 발송 결과를 확인할 수 있다.
 *
 * <p>{@link Executor}를 직접 빈으로 등록하지 않는 이유: Spring Boot는 사용자 {@code Executor} 빈이 있으면
 * 기본 {@code applicationTaskExecutor}를 만들지 않으므로, 앱 전체에 영향을 주지 않도록 전용 타입으로 감싼다.
 *
 * <p>앱 종료(컨텍스트 닫기) 때 {@link #close()}가 불려 새 작업을 받지 않고, 진행 중인 발송을 최대
 * {@link #TERMINATION_TIMEOUT}(10초) 기다린 뒤 닫는다 (BE-021, audit-core C-19).
 */
public final class VerificationMailExecutor implements AutoCloseable {

    /** 앱 종료 때 진행 중인 인증 메일 발송을 기다리는 최대 시간. */
    public static final Duration TERMINATION_TIMEOUT = Duration.ofSeconds(10);

    private final Executor delegate;

    public VerificationMailExecutor(Executor delegate) {
        this.delegate = Objects.requireNonNull(delegate, "delegate");
    }

    /** 작업마다 가상 스레드 1개(스레드 이름 {@code verification-mail-}), 동시 실행 수 제한 없음. 기본 빈. */
    public static VerificationMailExecutor virtualThreads() {
        return virtualThreads(TERMINATION_TIMEOUT);
    }

    static VerificationMailExecutor virtualThreads(Duration terminationTimeout) {
        SimpleAsyncTaskExecutor executor = new SimpleAsyncTaskExecutor("verification-mail-");
        executor.setVirtualThreads(true);
        executor.setTaskTerminationTimeout(terminationTimeout.toMillis());
        return new VerificationMailExecutor(executor);
    }

    /** 부른 스레드에서 바로 실행한다. 테스트용. */
    public static VerificationMailExecutor sync() {
        return new VerificationMailExecutor(Runnable::run);
    }

    void execute(Runnable task) {
        delegate.execute(task);
    }

    /**
     * 새 작업을 받지 않고, 진행 중인 작업이 끝나기를 종료 대기 시간까지 기다린다. 빈 종료 메서드다.
     * 감싼 실행기가 닫을 수 있는 것({@link AutoCloseable})일 때만 닫고, 그렇지 않으면(예: {@link #sync()}) 아무것도 하지 않는다.
     */
    @Override
    public void close() throws Exception {
        if (delegate instanceof AutoCloseable closeable) {
            closeable.close();
        }
    }
}
