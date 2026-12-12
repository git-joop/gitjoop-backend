package com.gitjoop.batch.schedule;

import com.gitjoop.batch.repoinfo.RepoInfoRefresher;
import java.util.concurrent.CancellationException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;

public class RepoInfoScheduler {

    private static final Logger log = LoggerFactory.getLogger(RepoInfoScheduler.class);

    public static final String DEFAULT_CRON = "0 30 3 * * *";

    private final RepoInfoRefresher refresher;

    public RepoInfoScheduler(RepoInfoRefresher refresher) {
        this.refresher = refresher;
    }

    @Scheduled(cron = "${gitjoop.schedule.repo-info-cron:" + DEFAULT_CRON + "}", zone = "Asia/Seoul")
    public void refresh() {
        try {
            refresher.refresh();
        } catch (CancellationException e) {
            log.info("레포 정보 갱신 중단(인터럽트)");
        } catch (RuntimeException e) {
            log.error("레포 정보 갱신 실패", e);
        }
    }
}
