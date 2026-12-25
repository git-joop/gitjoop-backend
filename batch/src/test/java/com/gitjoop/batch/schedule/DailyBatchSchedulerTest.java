package com.gitjoop.batch.schedule;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;

/** tick 스레드와 작업 스레드의 나눔: tick마다 멈춘 발송 끝내기, 단계 진행 1개씩, 진행 중에도 시각 규칙, 닫을 때 인터럽트. */
class DailyBatchSchedulerTest {

    private final DailyBatchRunner runner = mock(DailyBatchRunner.class);
    private final DailyBatchScheduler scheduler = new DailyBatchScheduler(runner);

    @Test
    void tick마다_작업_스레드가_단계를_진행하기_전에_멈춘_발송을_끝낸다() throws Exception {
        Semaphore advances = new Semaphore(0);
        AtomicInteger calls = new AtomicInteger();
        CountDownLatch ticksDone = new CountDownLatch(1);
        doAnswer(inv -> {
                    advances.release();
                    if (calls.incrementAndGet() >= 2) {
                        ticksDone.await(5, TimeUnit.SECONDS);
                    }
                    return null;
                })
                .when(runner)
                .advanceToday();

        scheduler.tick();
        verify(runner, timeout(5000)).advanceToday();
        assertThat(advances.tryAcquire(5, TimeUnit.SECONDS)).isTrue();
        tickUntilNextAdvance(advances);
        ticksDone.countDown();
        verify(runner, timeout(5000).times(2)).advanceToday();

        InOrder order = inOrder(runner);
        order.verify(runner).checkClock();
        order.verify(runner).finishStuckSends();
        order.verify(runner).advanceToday();
        order.verify(runner).finishStuckSends();
        order.verify(runner).advanceToday();
        verify(runner, times(2)).finishStuckSends();
        scheduler.destroy();
    }

    @Test
    void 단계가_도는_동안에도_tick은_시각_규칙을_보고_단계_진행은_겹치지_않는다() throws Exception {
        CountDownLatch started = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        doAnswer(inv -> {
                    started.countDown();
                    release.await(5, TimeUnit.SECONDS);
                    return null;
                })
                .when(runner)
                .advanceToday();

        scheduler.tick();
        assertThat(started.await(5, TimeUnit.SECONDS)).isTrue();
        scheduler.tick();
        scheduler.tick();

        verify(runner, times(3)).checkClock();
        verify(runner, times(1)).advanceToday();
        release.countDown();
        scheduler.destroy();
    }

    /**
     * 단계 진행이 한 번 더 시작될 때까지 tick을 다시 부른다. 앞 단계 진행이 아직 끝나지 않았으면(겹침 방지) 그 tick은 단계 진행을 건너뛰므로,
     * 한 번의 tick이 아니라 "앞 단계 진행이 끝난 뒤의 tick"을 조건으로 기다린다. 단계 진행이 시작되면 바로 깨어나고, 5초 안에 되지 않으면 실패.
     * 두 번째 단계 진행은 tick을 그만 부를 때까지 붙잡아 두므로(겹침 방지가 걸려 있음) 늦게 깨어나도 세 번째 단계 진행이 시작되지 않는다.
     */
    private void tickUntilNextAdvance(Semaphore advances) throws InterruptedException {
        long until = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        do {
            assertThat(System.nanoTime() - until).as("다음 단계 진행을 5초 기다림").isNegative();
            scheduler.tick();
        } while (!advances.tryAcquire(20, TimeUnit.MILLISECONDS));
    }

    @Test
    void 앱이_닫히면_작업_스레드를_인터럽트한다() throws Exception {
        CountDownLatch started = new CountDownLatch(1);
        AtomicBoolean interrupted = new AtomicBoolean();
        doAnswer(inv -> {
                    started.countDown();
                    try {
                        Thread.sleep(10_000);
                    } catch (InterruptedException e) {
                        interrupted.set(true);
                    }
                    return null;
                })
                .when(runner)
                .advanceToday();

        scheduler.tick();
        assertThat(started.await(5, TimeUnit.SECONDS)).isTrue();
        scheduler.destroy();
        assertThat(interrupted).isTrue();
    }
}
