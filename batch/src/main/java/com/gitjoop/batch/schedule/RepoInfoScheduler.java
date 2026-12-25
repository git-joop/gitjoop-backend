package com.gitjoop.batch.schedule;

import com.gitjoop.batch.repoinfo.RepoInfoRefresher;
import java.time.Duration;
import org.springframework.beans.factory.DisposableBean;
import org.springframework.scheduling.annotation.Scheduled;

public class RepoInfoScheduler implements DisposableBean {

    public static final String DEFAULT_CRON = "0 30 3 * * *";

    static final Duration INTERRUPT_WAIT = Duration.ofSeconds(30);

    private final RepoInfoRefresher refresher;
    private final ScheduledJobWorker worker = new ScheduledJobWorker("레포 정보 갱신", "repo-info");

    public RepoInfoScheduler(RepoInfoRefresher refresher) {
        this.refresher = refresher;
    }

    @Scheduled(cron = "${gitjoop.schedule.repo-info-cron:" + DEFAULT_CRON + "}", zone = "Asia/Seoul")
    public void refresh() {
        worker.execute(refresher::refresh);
    }

    @Override
    public void destroy() throws InterruptedException {
        worker.interruptAndWait(INTERRUPT_WAIT);
    }
}
