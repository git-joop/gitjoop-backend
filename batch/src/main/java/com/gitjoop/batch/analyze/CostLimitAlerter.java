package com.gitjoop.batch.analyze;

import com.gitjoop.core.config.GitjoopProperties;
import com.gitjoop.core.intro.IntroductionRepository;
import com.gitjoop.core.port.OperatorAlertPort;
import com.gitjoop.core.run.DailyRun;
import com.gitjoop.core.view.AlertType;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.util.Objects;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * AI 비용 한도(F-032)의 누적 비용과 운영자 알림 {@code AI_COST_LIMIT}.
 * 알림은 누적이 한도를 넘으면(남은 레포가 없어도) 보내고, {@code daily_run.ai_cost_limit_alerted_at}으로 그날 1통만
 * 보낸다(먼저 기록·커밋한 뒤 보냄, 보내기에 실패해도 다시 보내지 않음). 확인 시점(호출 직전·단계 끝)은
 * {@link LlmAnalyzeStep}이 정한다.
 */
@Component
class CostLimitAlerter {

    private static final Logger log = LoggerFactory.getLogger(CostLimitAlerter.class);

    private final IntroductionRepository introductions;
    private final OperatorAlertPort alerts;
    private final GitjoopProperties properties;
    private final EntityManager em;
    private final TransactionTemplate tx;
    private final Clock clock;

    CostLimitAlerter(
            IntroductionRepository introductions,
            OperatorAlertPort alerts,
            GitjoopProperties properties,
            EntityManager em,
            PlatformTransactionManager transactionManager,
            Clock clock) {
        this.introductions = introductions;
        this.alerts = alerts;
        this.properties = properties;
        this.em = em;
        this.tx = new TransactionTemplate(transactionManager);
        this.clock = clock;
    }

    /** 그날 누적 AI 비용(저장된 {@code cost_usd} 합, 02-architecture.md §4.2). */
    BigDecimal spentInDb(long runId) {
        return Objects.requireNonNull(tx.execute(status -> {
            BigDecimal sum = introductions.sumCostUsdOfRun(runId);
            return sum == null ? BigDecimal.ZERO : sum;
        }));
    }

    /** 누적 비용이 하루 한도를 넘었으면 true. */
    boolean overLimit(BigDecimal spent) {
        return spent.compareTo(properties.llm().dailyCostLimitUsd()) > 0;
    }

    /** 누적 비용이 한도를 넘었고 그날 아직 보내지 않았으면 운영자 알림을 1통 보낸다. */
    void alertIfOverLimit(long runId, BigDecimal spentNow) {
        if (!overLimit(spentNow)) {
            return;
        }
        DailyRun run = tx.execute(status -> {
            DailyRun locked = em.find(DailyRun.class, runId, LockModeType.PESSIMISTIC_WRITE);
            if (locked.getAiCostLimitAlertedAt() != null) {
                return null;
            }
            locked.setAiCostLimitAlertedAt(clock.instant());
            locked.setUpdatedAt(clock.instant());
            return locked;
        });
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
            log.warn("AI 비용 한도 운영자 알림 실패 (run {}): {}", runId, e.toString());
        }
    }
}
