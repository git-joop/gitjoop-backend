package com.gitjoop.batch.schedule;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;

import java.time.Duration;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.jupiter.api.Test;

/** BE-116: 03:30·08:30 작업이 쓰는 작업 스레드 1개의 종료 처리(02-architecture.md §2.7 "앱 종료"). */
class ScheduledJobWorkerTest {

    private static final Duration HOUR = Duration.ofHours(1);
    private static final Duration SOON = Duration.ofSeconds(30);

    private final ScheduledJobWorker worker = new ScheduledJobWorker("테스트 작업", "test-job");

    @Test
    void 작업이_돌지_않을_때_닫으면_기다리지_않는다() {
        assertTimeoutPreemptively(SOON, () -> worker.finishOrInterrupt(HOUR, HOUR));
        assertTimeoutPreemptively(SOON, () -> new ScheduledJobWorker("x", "x").interruptAndWait(HOUR));
    }

    @Test
    void 작업이_끝난_뒤_닫아도_기다리지_않는다() throws Exception {
        CountDownLatch done = new CountDownLatch(1);
        worker.execute(done::countDown);
        assertThat(done.await(30, TimeUnit.SECONDS)).isTrue();

        assertTimeoutPreemptively(SOON, () -> worker.finishOrInterrupt(HOUR, HOUR));
    }

    @Test
    void 이름이_붙은_플랫폼_스레드에서_돌고_닫힌_뒤에는_작업을_시작하지_않는다() throws Exception {
        AtomicBoolean named = new AtomicBoolean();
        AtomicBoolean late = new AtomicBoolean();
        worker.execute(() -> named.set(!Thread.currentThread().isVirtual()
                && Thread.currentThread().getName().equals("test-job")));
        worker.finishOrInterrupt(SOON, SOON);

        worker.execute(() -> late.set(true));

        assertThat(named).isTrue();
        assertThat(late).isFalse();
    }

    @Test
    void 기다리던_스레드가_인터럽트되면_작업도_인터럽트한다() throws Exception {
        CountDownLatch started = new CountDownLatch(1);
        CountDownLatch interrupted = new CountDownLatch(1);
        worker.execute(() -> {
            started.countDown();
            try {
                new CountDownLatch(1).await();
            } catch (InterruptedException e) {
                interrupted.countDown();
            }
        });
        assertThat(started.await(30, TimeUnit.SECONDS)).isTrue();

        Thread.currentThread().interrupt();
        assertThatThrownBy(() -> worker.finishOrInterrupt(HOUR, HOUR)).isInstanceOf(InterruptedException.class);

        assertThat(interrupted.await(30, TimeUnit.SECONDS)).isTrue();
    }
}
