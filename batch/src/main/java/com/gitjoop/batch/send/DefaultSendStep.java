package com.gitjoop.batch.send;

import com.gitjoop.batch.support.Pauser;
import com.gitjoop.core.config.GitjoopProperties;
import com.gitjoop.core.delivery.Delivery;
import com.gitjoop.core.delivery.DeliveryRecipient;
import com.gitjoop.core.delivery.DeliveryRepository;
import com.gitjoop.core.delivery.DeliveryStatus;
import com.gitjoop.core.delivery.RecipientKind;
import com.gitjoop.core.delivery.SendQuota;
import com.gitjoop.core.digest.DigestService;
import com.gitjoop.core.log.LogSafe;
import com.gitjoop.core.run.DailyRun;
import com.gitjoop.core.run.DailyRunRepository;
import com.gitjoop.core.subscription.Subscriber;
import com.gitjoop.core.subscription.SubscriberRepository;
import com.gitjoop.core.subscription.SubscriberStatus;
import com.gitjoop.core.view.DigestView;
import com.gitjoop.mail.send.DailyMailService;
import com.gitjoop.mail.send.MailQuotaExceededException;
import com.gitjoop.mail.send.MailRateLimitedException;
import com.gitjoop.mail.send.MailSendException;
import com.gitjoop.mail.send.MailSendResult;
import jakarta.persistence.EntityManager;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CancellationException;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

@Service
public class DefaultSendStep implements SendStep {

    private static final Logger log = LoggerFactory.getLogger(DefaultSendStep.class);
    private static final int MAX_FAILURE_REASON = 1000;
    static final long DEFAULT_RETRY_AFTER_SECONDS = 1;
    static final long MAX_RETRY_AFTER_SECONDS = 10;
    private static final Duration DEFAULT_RETRY_AFTER = Duration.ofSeconds(DEFAULT_RETRY_AFTER_SECONDS);
    private static final Duration MAX_RETRY_AFTER = Duration.ofSeconds(MAX_RETRY_AFTER_SECONDS);
    static final Duration SAVE_RETRY_INTERVAL = Duration.ofSeconds(10);
    static final Duration SAVE_RETRY_LIMIT = Duration.ofMinutes(10);

    private final DailyRunRepository runs;
    private final DigestService digests;
    private final DailyMailService mail;
    private final DeliveryRepository deliveries;
    private final SubscriberRepository subscribers;
    private final EntityManager em;
    private final Clock clock;
    private final TransactionTemplate tx;
    private final Pauser pauser;
    private final Duration callInterval;

    private final int rateLimitRetries;

    public DefaultSendStep(
            DailyRunRepository runs,
            DigestService digests,
            DailyMailService mail,
            DeliveryRepository deliveries,
            SubscriberRepository subscribers,
            EntityManager em,
            Clock clock,
            PlatformTransactionManager transactionManager,
            ObjectProvider<Pauser> pauser,
            GitjoopProperties properties) {
        this.runs = runs;
        this.digests = digests;
        this.mail = mail;
        this.deliveries = deliveries;
        this.subscribers = subscribers;
        this.em = em;
        this.clock = clock;
        this.tx = new TransactionTemplate(transactionManager);
        this.tx.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        this.pauser = pauser.getIfAvailable(Pauser::system);
        this.callInterval = Duration.ofNanos(1_000_000_000L / properties.send().maxPerSecond());
        this.rateLimitRetries = properties.send().rateLimitRetries();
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
        List<Outcome> unsaved = new ArrayList<>();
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
                saveOrKeep(new Outcome.Failed(deliveryId, failureReason(false, e)), unsaved);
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
            } catch (MailQuotaExceededException e) {
                int left = pending.size() - sent - failed - skipped;
                log.warn(
                        "{} {} 발송 한도 초과: 발송 행 {}에서 멈추고 남은 {}행을 보내지 않는다",
                        run.getRunDate(),
                        e.quota().label(),
                        deliveryId,
                        left);
                saveOrKeep(new Outcome.QuotaExceeded(deliveryId, runId, e.quota()), unsaved);
                failed += left;
                break;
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
                saveOrKeep(new Outcome.Failed(deliveryId, failureReason(recipient.operator(), e)), unsaved);
                failed++;
                continue;
            }
            saveOrKeep(
                    new Outcome.Sent(deliveryId, clock.instant(), result == null ? null : result.messageId()), unsaved);
            sent++;
        }
        if (!saveRemaining(run, unsaved)) {
            throw cancelled(run, sent, failed, skipped);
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
                if (!pause(wait) || !pacer.awaitTurn()) {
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

        void markCall() {
            lastCallNanos = pauser.nanoTime();
            called = true;
        }
    }

    private void fixRecipients(long runId) {
        DailyRun run = em.find(DailyRun.class, runId);
        if (deliveries.countOfRun(run) > 0) {
            return;
        }
        Instant now = clock.instant();
        List<Delivery> rows = new ArrayList<>();
        if (Boolean.TRUE.equals(run.getPreview())) {
            rows.add(Delivery.forOperator(run, now));
        } else {
            for (Subscriber s : subscribers.findRecipientsOfRun(SubscriberStatus.ACTIVE, runId)) {
                rows.add(Delivery.forSubscriber(run, s, now));
            }
        }
        rows.forEach(em::persist);
        log.info("{} 발송 대상 고정: {}행 (미리보기 {})", run.getRunDate(), rows.size(), run.getPreview());
    }

    private List<Long> pendingIds(long runId) {
        return deliveries.findIdsOfRunByStatus(runId, DeliveryStatus.PENDING);
    }

    private Optional<Recipient> claim(long deliveryId) {
        // 갱신이 행을 잠가 커밋 전에는 수신 거부 삭제가 끼어들지 못한다.
        int updated = deliveries.markSendingIfStatus(
                deliveryId, DeliveryStatus.PENDING, DeliveryStatus.SENDING, clock.instant());
        if (updated == 0) {
            return Optional.empty();
        }
        DeliveryRecipient row = deliveries.findRecipient(deliveryId).orElseThrow();
        return Optional.of(new Recipient(
                row.kind() == RecipientKind.OPERATOR, row.subscriberId(), row.email(), row.unsubscribeToken()));
    }

    private void saveOrKeep(Outcome outcome, List<Outcome> unsaved) {
        if (!save(outcome)) {
            unsaved.add(outcome);
        }
    }

    private boolean save(Outcome outcome) {
        try {
            tx.executeWithoutResult(status -> {
                switch (outcome) {
                    case Outcome.Sent sent ->
                        deliveries.markSent(sent.deliveryId(), DeliveryStatus.SENT, sent.sentAt(), sent.messageId());
                    case Outcome.Failed failed ->
                        deliveries.markFailed(failed.deliveryId(), DeliveryStatus.FAILED, failed.reason());
                    case Outcome.QuotaExceeded exceeded ->
                        deliveries.markFailedWithPending(
                                exceeded.runId(),
                                exceeded.deliveryId(),
                                DeliveryStatus.PENDING,
                                DeliveryStatus.FAILED,
                                exceeded.quota().failureReason());
                }
            });
            return true;
        } catch (RuntimeException e) {
            log.error("발송 행 {} 결과 기록 실패: {}", outcome.deliveryId(), LogSafe.describe(e));
            return false;
        }
    }

    private boolean saveRemaining(DailyRun run, List<Outcome> unsaved) {
        long startedNanos = pauser.nanoTime();
        while (!unsaved.isEmpty()) {
            if (Thread.currentThread().isInterrupted()) {
                return false;
            }
            if (saveTimedOut(startedNanos)) {
                throw new IllegalStateException(
                        "발송 결과 " + unsaved.size() + "건을 " + SAVE_RETRY_LIMIT + " 안에 저장하지 못함: " + run.getRunDate());
            }
            log.warn("{} 저장하지 못한 발송 결과 {}건을 {} 뒤 다시 쓴다", run.getRunDate(), unsaved.size(), SAVE_RETRY_INTERVAL);
            if (!pause(SAVE_RETRY_INTERVAL)) {
                return false;
            }
            Iterator<Outcome> remaining = unsaved.iterator();
            do {
                if (save(remaining.next())) {
                    remaining.remove();
                }
            } while (remaining.hasNext() && !Thread.currentThread().isInterrupted() && !saveTimedOut(startedNanos));
        }
        return true;
    }

    private boolean saveTimedOut(long startedNanos) {
        return pauser.nanoTime() - startedNanos >= SAVE_RETRY_LIMIT.toNanos();
    }

    private boolean pause(Duration duration) {
        try {
            pauser.pause(duration);
            return true;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return false;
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

    private sealed interface Outcome {

        long deliveryId();

        record Sent(
                long deliveryId, Instant sentAt, @Nullable String messageId) implements Outcome {}

        record Failed(long deliveryId, String reason) implements Outcome {}

        record QuotaExceeded(long deliveryId, long runId, SendQuota quota) implements Outcome {}
    }
}
