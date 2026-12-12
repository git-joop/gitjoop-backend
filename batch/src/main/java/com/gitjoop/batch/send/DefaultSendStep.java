package com.gitjoop.batch.send;

import com.gitjoop.core.delivery.Delivery;
import com.gitjoop.core.delivery.DeliveryStatus;
import com.gitjoop.core.delivery.RecipientKind;
import com.gitjoop.core.log.LogSafe;
import com.gitjoop.core.run.DailyRun;
import com.gitjoop.core.run.DailyRunRepository;
import com.gitjoop.core.subscription.Subscriber;
import com.gitjoop.core.subscription.SubscriberStatus;
import com.gitjoop.core.view.DigestView;
import com.gitjoop.core.view.digest.DigestService;
import com.gitjoop.mail.send.DailyMailService;
import com.gitjoop.mail.send.MailRateLimitedException;
import com.gitjoop.mail.send.MailSendException;
import com.gitjoop.mail.send.MailSendResult;
import jakarta.persistence.EntityManager;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CancellationException;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

@Service
public class DefaultSendStep implements SendStep {

    private static final Logger log = LoggerFactory.getLogger(DefaultSendStep.class);
    private static final int MAX_FAILURE_REASON = 1000;
    static final int DEFAULT_MAX_PER_SECOND = 5;

    static final int DEFAULT_RATE_LIMIT_RETRIES = 3;
    static final long DEFAULT_RETRY_AFTER_SECONDS = 1;
    static final long MAX_RETRY_AFTER_SECONDS = 10;
    private static final Duration DEFAULT_RETRY_AFTER = Duration.ofSeconds(DEFAULT_RETRY_AFTER_SECONDS);
    private static final Duration MAX_RETRY_AFTER = Duration.ofSeconds(MAX_RETRY_AFTER_SECONDS);

    private final DailyRunRepository runs;
    private final DigestService digests;
    private final DailyMailService mail;
    private final EntityManager em;
    private final Clock clock;
    private final TransactionTemplate tx;
    private final Pauser pauser;
    private final Duration callInterval;

    private final int rateLimitRetries;

    @Autowired
    public DefaultSendStep(
            DailyRunRepository runs,
            DigestService digests,
            DailyMailService mail,
            EntityManager em,
            Clock clock,
            PlatformTransactionManager transactionManager,
            ObjectProvider<Pauser> pauser,
            @Value("${gitjoop.send.max-per-second:" + DEFAULT_MAX_PER_SECOND + "}") int maxPerSecond,
            @Value("${gitjoop.send.rate-limit-retries:" + DEFAULT_RATE_LIMIT_RETRIES + "}") int rateLimitRetries) {
        this(
                runs,
                digests,
                mail,
                em,
                clock,
                transactionManager,
                pauser.getIfAvailable(Pauser::system),
                maxPerSecond,
                rateLimitRetries);
    }

    public DefaultSendStep(
            DailyRunRepository runs,
            DigestService digests,
            DailyMailService mail,
            EntityManager em,
            Clock clock,
            PlatformTransactionManager transactionManager) {
        this(
                runs,
                digests,
                mail,
                em,
                clock,
                transactionManager,
                Pauser.system(),
                DEFAULT_MAX_PER_SECOND,
                DEFAULT_RATE_LIMIT_RETRIES);
    }

    public DefaultSendStep(
            DailyRunRepository runs,
            DigestService digests,
            DailyMailService mail,
            EntityManager em,
            Clock clock,
            PlatformTransactionManager transactionManager,
            Pauser pauser,
            int maxPerSecond,
            int rateLimitRetries) {
        if (maxPerSecond < 1) {
            throw new IllegalStateException("gitjoop.send.max-per-second는 1 이상이어야 합니다: " + maxPerSecond);
        }
        if (rateLimitRetries < 0) {
            throw new IllegalStateException("gitjoop.send.rate-limit-retries는 0 이상이어야 합니다: " + rateLimitRetries);
        }
        this.runs = runs;
        this.digests = digests;
        this.mail = mail;
        this.em = em;
        this.clock = clock;
        this.tx = new TransactionTemplate(transactionManager);
        this.tx.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        this.pauser = pauser;
        this.callInterval = Duration.ofNanos(1_000_000_000L / maxPerSecond);
        this.rateLimitRetries = rateLimitRetries;
    }

    @Override
    public Result run(long runId) {
        DailyRun run = runs.findById(runId).orElseThrow(() -> new IllegalStateException("daily_run이 없다: " + runId));
        if (run.getPreview() == null) {
            throw new IllegalStateException("메일 준비(PrepareStep)가 끝나지 않아 발송할 수 없다: " + run.getRunDate());
        }
        DigestView digest = digests.build(run);

        tx.executeWithoutResult(status -> fixRecipients(runId));
        List<Long> pending = tx.execute(status -> pendingIds(runId));

        int sent = 0;
        int failed = 0;
        int skipped = 0;
        Pacer pacer = new Pacer();
        for (Long deliveryId : pending) {
            if (Thread.currentThread().isInterrupted()) {
                throw cancelled(run, sent, failed, skipped);
            }
            if (!pacer.awaitTurn()) {
                throw cancelled(run, sent, failed, skipped);
            }
            Recipient recipient;
            try {
                recipient = tx.execute(status -> claim(deliveryId)).orElse(null);
            } catch (RuntimeException e) {
                log.warn("{} 발송 행 {} 준비 실패: {}", run.getRunDate(), deliveryId, LogSafe.describe(e));
                markFailed(deliveryId, null, e);
                failed++;
                continue;
            }
            if (recipient == null) {
                skipped++;
                continue;
            }
            MailSendResult result;
            try {
                result = sendWithRateLimitRetries(run, deliveryId, recipient, digest, pacer);
            } catch (CancellationException e) {
                throw cancelled(run, sent, failed, skipped);
            } catch (RuntimeException e) {
                // HTTP 클라이언트가 인터럽트를 오류로 바꿔 던졌을 수 있다.
                if (Thread.currentThread().isInterrupted()) {
                    throw cancelled(run, sent, failed, skipped);
                }
                log.warn(
                        "{} 발송 실패: 발송 행 {}, 구독자 {}: {}",
                        run.getRunDate(),
                        deliveryId,
                        recipient.subscriberIdForLog(),
                        LogSafe.describe(e));
                markFailed(deliveryId, recipient, e);
                failed++;
                continue;
            }
            markSent(deliveryId, result == null ? null : result.messageId());
            sent++;
        }
        log.info("{} 발송 끝: 보냄 {}, 실패 {}, 빠짐 {} (미리보기 {})", run.getRunDate(), sent, failed, skipped, run.getPreview());
        return new Result(sent, failed, skipped);
    }

    private static CancellationException cancelled(DailyRun run, int sent, int failed, int skipped) {
        log.warn("{} 발송 중단(인터럽트): 보냄 {}, 실패 {}, 빠짐 {}, 남은 대기 행은 그대로 둔다", run.getRunDate(), sent, failed, skipped);
        return new CancellationException("발송 단계가 인터럽트되어 중단됨: " + run.getRunDate());
    }

    private MailSendResult sendWithRateLimitRetries(
            DailyRun run, long deliveryId, Recipient recipient, DigestView digest, Pacer pacer) {
        for (int retry = 0; ; retry++) {
            try {
                pacer.markCall();
                return recipient.operator()
                        ? mail.sendPreview(digest)
                        : mail.sendToSubscriber(digest, recipient.email(), recipient.unsubscribeToken());
            } catch (MailRateLimitedException e) {
                if (retry >= rateLimitRetries || Thread.currentThread().isInterrupted()) {
                    throw e;
                }
                Duration wait = retryWait(e);
                log.warn(
                        "{} 발송 429: 발송 행 {}, 구독자 {}, {}ms 뒤 다시 보냄 ({}/{})",
                        run.getRunDate(),
                        deliveryId,
                        recipient.subscriberIdForLog(),
                        wait.toMillis(),
                        retry + 1,
                        rateLimitRetries);
                if (!pacer.pause(wait) || !pacer.awaitTurn()) {
                    throw new CancellationException("429 뒤 기다리는 중 인터럽트됨");
                }
            }
        }
    }

    static Duration retryWait(MailRateLimitedException e) {
        Duration wait = e.retryAfter().orElse(DEFAULT_RETRY_AFTER);
        if (wait.isNegative()) {
            return Duration.ZERO;
        }
        return wait.compareTo(MAX_RETRY_AFTER) > 0 ? MAX_RETRY_AFTER : wait;
    }

    private final class Pacer {

        private long lastCallNanos;
        private boolean called;

        boolean awaitTurn() {
            if (!called) {
                return true;
            }
            long elapsed = pauser.nanoTime() - lastCallNanos;
            long remaining = callInterval.toNanos() - elapsed;
            return remaining <= 0 || pause(Duration.ofNanos(remaining));
        }

        boolean pause(Duration duration) {
            try {
                pauser.pause(duration);
                return true;
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return false;
            }
        }

        void markCall() {
            lastCallNanos = pauser.nanoTime();
            called = true;
        }
    }

    private void fixRecipients(long runId) {
        DailyRun run = em.find(DailyRun.class, runId);
        Long existing = em.createQuery("select count(d) from Delivery d where d.run = :run", Long.class)
                .setParameter("run", run)
                .getSingleResult();
        if (existing > 0) {
            return;
        }
        Instant now = clock.instant();
        List<Delivery> rows = new ArrayList<>();
        if (Boolean.TRUE.equals(run.getPreview())) {
            rows.add(Delivery.forOperator(run, now));
        } else {
            List<Subscriber> active = em.createQuery(
                            "select s from Subscriber s where s.status = :active"
                                    + " and (s.welcomeRunId is null or s.welcomeRunId <> :runId) order by s.id",
                            Subscriber.class)
                    .setParameter("active", SubscriberStatus.ACTIVE)
                    .setParameter("runId", runId)
                    .getResultList();
            for (Subscriber s : active) {
                rows.add(Delivery.forSubscriber(run, s, now));
            }
        }
        rows.forEach(em::persist);
        log.info("{} 발송 대상 고정: {}행 (미리보기 {})", run.getRunDate(), rows.size(), run.getPreview());
    }

    private List<Long> pendingIds(long runId) {
        return em.createQuery(
                        "select d.id from Delivery d where d.run.id = :runId and d.status = :pending"
                                + " order by d.id",
                        Long.class)
                .setParameter("runId", runId)
                .setParameter("pending", DeliveryStatus.PENDING)
                .getResultList();
    }

    private Optional<Recipient> claim(long deliveryId) {
        // 갱신이 행을 잠가 커밋 전에는 수신 거부 삭제가 끼어들지 못한다.
        int updated = em.createQuery("update Delivery d set d.status = :sending, d.sendingAt = :now"
                        + " where d.id = :id and d.status = :pending")
                .setParameter("sending", DeliveryStatus.SENDING)
                .setParameter("now", clock.instant())
                .setParameter("id", deliveryId)
                .setParameter("pending", DeliveryStatus.PENDING)
                .executeUpdate();
        if (updated == 0) {
            return Optional.empty();
        }
        Object[] row = em.createQuery(
                        "select d.recipientKind, s.id, s.email, s.unsubscribeToken"
                                + " from Delivery d left join d.subscriber s where d.id = :id",
                        Object[].class)
                .setParameter("id", deliveryId)
                .getSingleResult();
        return Optional.of(
                new Recipient(row[0] == RecipientKind.OPERATOR, (Long) row[1], (String) row[2], (String) row[3]));
    }

    private void markSent(long deliveryId, @Nullable String messageId) {
        try {
            tx.executeWithoutResult(status -> em.createQuery("update Delivery d set d.status = :sent,"
                            + " d.sentAt = :now, d.messageId = :messageId where d.id = :id")
                    .setParameter("sent", DeliveryStatus.SENT)
                    .setParameter("now", clock.instant())
                    .setParameter("messageId", messageId)
                    .setParameter("id", deliveryId)
                    .executeUpdate());
        } catch (RuntimeException e) {
            log.error("발송 행 {} 보냄 기록 실패: {}", deliveryId, LogSafe.describe(e));
        }
    }

    private void markFailed(long deliveryId, @Nullable Recipient recipient, Exception cause) {
        try {
            tx.executeWithoutResult(status -> em.createQuery(
                            "update Delivery d set d.status = :failed," + " d.failureReason = :reason where d.id = :id")
                    .setParameter("failed", DeliveryStatus.FAILED)
                    .setParameter("reason", failureReason(recipient != null && recipient.operator(), cause))
                    .setParameter("id", deliveryId)
                    .executeUpdate());
        } catch (RuntimeException e) {
            log.error("발송 행 {} 실패 기록 실패: {}", deliveryId, LogSafe.describe(e));
        }
    }

    static String failureReason(boolean operator, Throwable e) {
        String fixed = operator ? DailyMailService.PREVIEW_FAILURE : DailyMailService.DAILY_FAILURE;
        // 예외 메시지에는 이메일 주소가 들어 있을 수 있어 저장하지 않는다.
        String chain = LogSafe.describe(e);
        String reason = e instanceof MailSendException ? fixed + " (" + chain + ")" : chain;
        return reason.length() > MAX_FAILURE_REASON ? reason.substring(0, MAX_FAILURE_REASON) : reason;
    }

    private record Recipient(boolean operator, Long subscriberId, String email, String unsubscribeToken) {

        Object subscriberIdForLog() {
            return operator ? "운영자" : subscriberId;
        }
    }
}
