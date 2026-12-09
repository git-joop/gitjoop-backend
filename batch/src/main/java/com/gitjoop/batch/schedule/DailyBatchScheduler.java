package com.gitjoop.batch.schedule;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.DisposableBean;
import org.springframework.scheduling.annotation.Scheduled;

public class DailyBatchScheduler implements DisposableBean {

    private static final Logger log = LoggerFactory.getLogger(DailyBatchScheduler.class);

    private final DailyBatchRunner runner;
    private final ExecutorService worker = Executors.newSingleThreadExecutor(
            Thread.ofPlatform().name("daily-batch").factory());
    private final AtomicBoolean running = new AtomicBoolean();
    private volatile boolean recovered;

    public DailyBatchScheduler(DailyBatchRunner runner) {
        this.runner = runner;
    }

    @Scheduled(fixedDelayString = "${gitjoop.schedule.tick-interval:10s}")
    public void tick() {
        try {
            if (!recovered) {
                runner.recoverInterruptedSend();
                recovered = true;
            }
            runner.checkClock();
        } catch (RuntimeException e) {
            log.error("하루 배치 tick 실패", e);
            return;
        }
        if (running.compareAndSet(false, true)) {
            try {
                worker.execute(this::advance);
            } catch (RuntimeException e) {
                // 앱이 닫히는 중이라 작업을 받지 않는다.
                running.set(false);
            }
        }
    }

    private void advance() {
        try {
            runner.advanceToday();
        } catch (RuntimeException e) {
            log.error("하루 배치 단계 진행 실패", e);
        } finally {
            running.set(false);
        }
    }

    @Override
    public void destroy() throws InterruptedException {
        worker.shutdownNow();
        if (!worker.awaitTermination(30, TimeUnit.SECONDS)) {
            log.warn("하루 배치 작업 스레드가 30초 안에 끝나지 않음");
        }
    }
}
