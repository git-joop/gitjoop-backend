package com.gitjoop.batch.schedule;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;

/** tick 스레드와 작업 스레드의 나눔: 첫 tick의 발송 중단 처리, 단계 진행 1개씩, 진행 중에도 시각 규칙, 닫을 때 인터럽트. */
class DailyBatchSchedulerTest {

    private final DailyBatchRunner runner = mock(DailyBatchRunner.class);
    private final DailyBatchScheduler scheduler = new DailyBatchScheduler(runner);

    @Test
    void 첫_tick만_단계를_진행하기_전에_발송_도중_중단을_처리한다() throws Exception {
        scheduler.tick();
        verify(runner, timeout(5000)).advanceToday();
        scheduler.tick();
        verify(runner, timeout(5000).times(2)).advanceToday();

        InOrder order = inOrder(runner);
        order.verify(runner).recoverInterruptedSend();
        order.verify(runner).checkClock();
        order.verify(runner).advanceToday();
        verify(runner, times(1)).recoverInterruptedSend();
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
