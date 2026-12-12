package com.gitjoop.batch.schedule;

import com.gitjoop.batch.describe.DescribeJob;
import java.util.concurrent.CancellationException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;

public class RepoDescriptionScheduler {

    private static final Logger log = LoggerFactory.getLogger(RepoDescriptionScheduler.class);

    public static final String DEFAULT_CRON = "0 30 8 * * *";

    private final DescribeJob job;

    public RepoDescriptionScheduler(DescribeJob job) {
        this.job = job;
    }

    @Scheduled(cron = "${gitjoop.schedule.repo-description-cron:" + DEFAULT_CRON + "}", zone = "Asia/Seoul")
    public void describe() {
        try {
            job.run();
        } catch (CancellationException e) {
            log.info("레포 설명 작업 중단(인터럽트)");
        } catch (RuntimeException e) {
            log.error("레포 설명 작업 실패", e);
        }
    }
}
