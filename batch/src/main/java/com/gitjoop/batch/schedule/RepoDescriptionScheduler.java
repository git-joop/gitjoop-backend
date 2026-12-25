package com.gitjoop.batch.schedule;

import com.gitjoop.batch.describe.DescribeJob;
import java.time.Duration;
import org.springframework.beans.factory.DisposableBean;
import org.springframework.scheduling.annotation.Scheduled;

public class RepoDescriptionScheduler implements DisposableBean {

    public static final String DEFAULT_CRON = "0 30 8 * * *";

    static final Duration FINISH_GRACE = Duration.ofSeconds(25);

    static final Duration INTERRUPT_WAIT = Duration.ofSeconds(5);

    private final DescribeJob job;
    private final Duration finishGrace;
    private final Duration interruptWait;
    private final ScheduledJobWorker worker = new ScheduledJobWorker("레포 설명 작업", "repo-description");

    public RepoDescriptionScheduler(DescribeJob job, Duration finishGrace, Duration interruptWait) {
        this.job = job;
        this.finishGrace = finishGrace;
        this.interruptWait = interruptWait;
    }

    @Scheduled(cron = "${gitjoop.schedule.repo-description-cron:" + DEFAULT_CRON + "}", zone = "Asia/Seoul")
    public void describe() {
        worker.execute(job::run);
    }

    @Override
    public void destroy() throws InterruptedException {
        job.stopStartingRepos();
        worker.finishOrInterrupt(finishGrace, interruptWait);
    }
}
