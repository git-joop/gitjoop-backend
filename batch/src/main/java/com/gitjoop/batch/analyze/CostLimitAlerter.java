package com.gitjoop.batch.analyze;

import com.gitjoop.core.config.GitjoopProperties;
import com.gitjoop.core.describe.RepoDescriptionCallRepository;
import com.gitjoop.core.intro.Introduction;
import com.gitjoop.core.log.LogSafe;
import com.gitjoop.core.port.AlertType;
import com.gitjoop.core.port.OperatorAlertPort;
import com.gitjoop.core.run.DailyRun;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.util.Objects;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

@Component
class CostLimitAlerter {

    private static final Logger log = LoggerFactory.getLogger(CostLimitAlerter.class);

    private final RepoDescriptionCallRepository calls;
    private final OperatorAlertPort alerts;
    private final GitjoopProperties properties;
    private final EntityManager em;
    private final TransactionTemplate tx;
    private final Clock clock;

    CostLimitAlerter(
            RepoDescriptionCallRepository calls,
            OperatorAlertPort alerts,
            GitjoopProperties properties,
            EntityManager em,
            PlatformTransactionManager transactionManager,
            Clock clock) {
        this.calls = calls;
        this.alerts = alerts;
        this.properties = properties;
        this.em = em;
        this.tx = new TransactionTemplate(transactionManager);
        this.clock = clock;
    }

    BigDecimal spentInDb(long runId) {
        return Objects.requireNonNull(tx.execute(
                status -> calls.dailyAiCost(em.find(DailyRun.class, runId).getRunDate())));
    }

    BigDecimal spentOnDayOf(long introId) {
        return Objects.requireNonNull(tx.execute(status ->
                calls.dailyAiCost(em.find(Introduction.class, introId).getRun().getRunDate())));
    }

    boolean overLimit(BigDecimal spent) {
        return spent.compareTo(properties.llm().dailyCostLimitUsd()) > 0;
    }

    void alertIfOverLimit(long runId, BigDecimal spentNow) {
        if (!overLimit(spentNow)) {
            return;
        }
        DailyRun run = tx.execute(status -> {
                    DailyRun locked = em.find(DailyRun.class, runId, LockModeType.PESSIMISTIC_WRITE);
                    if (locked.getAiCostLimitAlertedAt() != null) {
                        return Optional.<DailyRun>empty();
                    }
                    locked.setAiCostLimitAlertedAt(clock.instant());
                    locked.setUpdatedAt(clock.instant());
                    return Optional.of(locked);
                })
                .orElse(null);
        if (run == null) {
            return;
        }
        String message =
                "오늘 누적 AI 비용이 $" + spentNow.setScale(4, RoundingMode.HALF_UP).toPlainString()
                        + "로 하루 한도 $" + properties.llm().dailyCostLimitUsd().toPlainString()
                        + "를 넘었어요. 이후 레포는 AI를 부르지 않고 짧은 소개로 저장해요.";
        try {
            alerts.sendAlert(AlertType.AI_COST_LIMIT, run.getRunDate(), message);
        } catch (RuntimeException e) {
            log.warn("AI 비용 한도 운영자 알림 실패 (run {}): {}", runId, LogSafe.describe(e));
        }
    }
}
