package com.gitjoop.batch.schedule;

import java.time.Duration;
import java.util.concurrent.CancellationException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeUnit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

final class ScheduledJobWorker {

    private static final Logger log = LoggerFactory.getLogger(ScheduledJobWorker.class);

    private final String jobName;
    private final ExecutorService executor;

    ScheduledJobWorker(String jobName, String threadName) {
        this.jobName = jobName;
        this.executor = Executors.newSingleThreadExecutor(
                Thread.ofPlatform().name(threadName).factory());
    }

    void execute(Runnable job) {
        try {
            executor.execute(() -> run(job));
        } catch (RejectedExecutionException e) {
            log.info("앱이 닫히는 중이라 {}을 시작하지 않습니다", jobName);
        }
    }

    void interruptAndWait(Duration wait) throws InterruptedException {
        executor.shutdownNow();
        if (!executor.awaitTermination(wait.toMillis(), TimeUnit.MILLISECONDS)) {
            log.warn("{} 스레드가 인터럽트 뒤 {} 안에 끝나지 않음", jobName, wait);
        }
    }

    void finishOrInterrupt(Duration grace, Duration wait) throws InterruptedException {
        executor.shutdown();
        try {
            if (executor.awaitTermination(grace.toMillis(), TimeUnit.MILLISECONDS)) {
                return;
            }
        } catch (InterruptedException e) {
            executor.shutdownNow();
            throw e;
        }
        log.info("{}이 {} 안에 끝나지 않아 인터럽트합니다", jobName, grace);
        interruptAndWait(wait);
    }

    private void run(Runnable job) {
        try {
            job.run();
        } catch (CancellationException e) {
            log.info("{} 중단(인터럽트)", jobName);
        } catch (RuntimeException e) {
            log.error("{} 실패", jobName, e);
        }
    }
}
