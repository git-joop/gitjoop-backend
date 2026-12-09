package com.gitjoop.batch.schedule;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.DisposableBean;
import org.springframework.scheduling.annotation.Scheduled;

/**
 * 하루 배치 tick (02-architecture.md §2.1). 간격은 {@code gitjoop.schedule.tick-interval}(기본 10초).
 *
 * <p>tick 스레드는 시각 규칙({@link DailyBatchRunner#checkClock()})만 보고, 단계 실행은 작업 스레드 1개에 맡긴다.
 * 그래서 AI 분석처럼 오래 걸리는 단계가 도는 중에도 08:05 {@code SEND_MISSED}를 제때 바꾼다(그 단계 결과는 상태를 바꾸지 못함).
 * 작업 스레드는 한 번에 하나만 돈다. 첫 tick은 단계를 부르기 전에 발송 도중 중단을 처리한다
 * ({@link DailyBatchRunner#recoverInterruptedSend()}). 앱이 닫힐 때 작업 스레드를 인터럽트하므로 단계는
 * {@link java.util.concurrent.CancellationException}으로 끝나고 상태는 그대로 남는다(§2.3 단계 도중 중단).
 */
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
            } catch (RuntimeException e) { // 닫히는 중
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
