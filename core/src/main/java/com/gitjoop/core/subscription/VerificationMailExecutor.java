package com.gitjoop.core.subscription;

import java.util.Objects;
import java.util.concurrent.Executor;

/**
 * 인증 메일을 보내는 실행기 (02-architecture.md §4.4, BE-014).
 *
 * <p>구독 신청은 DB 커밋 뒤 인증 메일 발송을 이 실행기에 맡기고 기다리지 않는다. 기본 빈은 가상 스레드로
 * 비동기 실행하고({@link VerificationMailExecutorConfiguration}), 테스트는 {@link #sync()}를
 * {@code @Primary} 빈으로 넣어 신청 직후 발송 결과를 확인할 수 있다.
 *
 * <p>{@link Executor}를 직접 빈으로 등록하지 않는 이유: Spring Boot는 사용자 {@code Executor} 빈이 있으면
 * 기본 {@code applicationTaskExecutor}를 만들지 않으므로, 앱 전체에 영향을 주지 않도록 전용 타입으로 감싼다.
 */
public final class VerificationMailExecutor {

    private final Executor delegate;

    public VerificationMailExecutor(Executor delegate) {
        this.delegate = Objects.requireNonNull(delegate, "delegate");
    }

    /** 부른 스레드에서 바로 실행한다. 테스트용. */
    public static VerificationMailExecutor sync() {
        return new VerificationMailExecutor(Runnable::run);
    }

    void execute(Runnable task) {
        delegate.execute(task);
    }
}
