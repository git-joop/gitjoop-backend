package com.gitjoop.batch.schedule;

import com.gitjoop.core.ops.DailyOpsStats;
import org.springframework.scheduling.annotation.Scheduled;

public class OpsStatSchedule {

    private final DailyOpsStats opsStats;

    public OpsStatSchedule(DailyOpsStats opsStats) {
        this.opsStats = opsStats;
    }

    @Scheduled(fixedDelayString = "${gitjoop.schedule.ops-stat-interval:10m}")
    public void refresh() {
        opsStats.refreshToday();
    }
}
