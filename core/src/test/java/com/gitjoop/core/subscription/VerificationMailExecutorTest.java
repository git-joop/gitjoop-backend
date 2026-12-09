package com.gitjoop.core.subscription;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;

/** BE-053(C-5 ①): 기본 실행기는 작업마다 이름이 verification-mail-로 시작하는 가상 스레드에서 돈다 (02 §4.4). */
class VerificationMailExecutorTest {

    @Test
    void 기본_실행기는_verification_mail_이름의_가상_스레드에서_실행한다() throws Exception {
        try (VerificationMailExecutor executor = VerificationMailExecutor.virtualThreads()) {
            CompletableFuture<Thread> first = new CompletableFuture<>();
            CompletableFuture<Thread> second = new CompletableFuture<>();

            executor.execute(() -> first.complete(Thread.currentThread()));
            executor.execute(() -> second.complete(Thread.currentThread()));

            Thread a = first.get(5, TimeUnit.SECONDS);
            Thread b = second.get(5, TimeUnit.SECONDS);
            assertThat(a.isVirtual()).isTrue();
            assertThat(a.getName()).startsWith("verification-mail-");
            assertThat(b.isVirtual()).isTrue();
            assertThat(b).isNotSameAs(a);
        }
    }

    @Test
    void 동기_실행기는_부른_스레드에서_바로_실행한다() throws Exception {
        try (VerificationMailExecutor executor = VerificationMailExecutor.sync()) {
            Thread[] ran = new Thread[1];

            executor.execute(() -> ran[0] = Thread.currentThread());

            assertThat(ran[0]).isSameAs(Thread.currentThread());
        }
    }
}
