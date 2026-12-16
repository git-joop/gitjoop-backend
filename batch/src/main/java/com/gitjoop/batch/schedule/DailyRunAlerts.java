package com.gitjoop.batch.schedule;

import com.gitjoop.core.log.LogSafe;
import com.gitjoop.core.port.AlertType;
import com.gitjoop.core.port.OperatorAlertPort;
import com.gitjoop.core.run.DailyRun;
import com.gitjoop.core.run.RunAlertRepository;
import java.time.Clock;
import java.time.LocalDate;
import java.util.Objects;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

@Component
public class DailyRunAlerts {

    private static final Logger log = LoggerFactory.getLogger(DailyRunAlerts.class);

    private final OperatorAlertPort alerts;
    private final RunAlertRepository runAlerts;
    private final Clock clock;

    public DailyRunAlerts(OperatorAlertPort alerts, RunAlertRepository runAlerts, Clock clock) {
        this.alerts = alerts;
        this.runAlerts = runAlerts;
        this.clock = clock;
    }

    void alertOnce(DailyRun run, String key, AlertType type, String message) {
        boolean first;
        try {
            first = runAlerts.markIfAbsent(Objects.requireNonNull(run.getId()), key, clock.instant());
        } catch (RuntimeException e) {
            log.error("운영자 알림 {} 기록 실패 ({}, {}). 보내지 않는다", key, run.getRunDate(), LogSafe.describe(e));
            return;
        }
        if (first) {
            alert(type, run.getRunDate(), message);
        }
    }

    void alert(AlertType type, LocalDate runDate, String message) {
        try {
            alerts.sendAlert(type, runDate, message);
        } catch (RuntimeException e) {
            log.error("운영자 알림 {}을 보내지 못함 ({}). 다시 보내지 않는다", type, runDate, e);
        }
    }
}
