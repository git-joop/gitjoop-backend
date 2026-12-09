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
import java.util.concurrent.CancellationException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * 6단계 발송 (02-architecture.md §2.3, §2.4, F-006, F-007).
 *
 * <ol>
 *   <li><b>대상 고정</b>: 그날 발송 행이 하나도 없을 때만, 한 트랜잭션에서 한꺼번에 만든다. 대상은 준비 단계가 고정한
 *       {@code daily_run.preview}로 정한다(설정값은 읽지 않음). 미리보기면 {@link Delivery#forOperator} 1행,
 *       아니면 그 시점의 활성 구독자마다 {@link Delivery#forSubscriber} 1행. 그 뒤에 인증한 구독자는 그날 받지 않는다.</li>
 *   <li><b>행마다</b>: "대기"인 행만 "보내는 중"으로 바꿔 커밋 → 메일 서비스 호출(트랜잭션 밖) → "보냄"/"실패" 커밋.
 *       "보내는 중"·"실패"·"보냄" 행은 다시 보내지 않는다. 수신 거부로 구독자 행이 지워지면 발송 행도
 *       DB {@code on delete cascade}로 지워지므로 남은 발송에서 빠진다.</li>
 *   <li>행마다 <b>어떤 예외</b>가 나도 그 행만 "실패"로 두고 다음 행으로 넘어간다(01-backend-setup.md §5.2).</li>
 *   <li><b>429 예외</b>(BE-020): {@link MailRateLimitedException}이면 그 행을 "보내는 중" 그대로 두고
 *       {@code Retry-After}만큼(없으면 {@value #DEFAULT_RETRY_AFTER_SECONDS}초, 최대
 *       {@value #MAX_RETRY_AFTER_SECONDS}초) 기다린 뒤 같은 행을 다시 보낸다. 행마다 최대
 *       {@code gitjoop.send.rate-limit-retries}번 다시 보내고, 그래도 429면 실패다. 429가 아닌 예외는 다시 보내지 않는다.</li>
 *   <li><b>발송 속도</b>(BE-020): 메일 서비스 호출(429 재시도 포함) 사이를 {@code 1초 / gitjoop.send.max-per-second}
 *       (기본 {@value #DEFAULT_MAX_PER_SECOND}) 이상 띄운다. 기다림은 {@link Pauser}로 한다.</li>
 *   <li><b>중단</b>: 스레드가 인터럽트되면(앱 종료 등) 다음 행으로 넘어가지 않고 남은 "대기" 행을 그대로 둔 채
 *       {@link CancellationException}을 던진다(§2.3 단계 도중 중단). 보내던 행(429 뒤 기다리던 행 포함)은
 *       "보내는 중"으로 남아 다시 보내지 않는다.</li>
 * </ol>
 * 로그·실패 사유에는 이메일 주소를 남기지 않는다(§4.3). {@code daily_run.status}는 바꾸지 않는다(BE-012).
 */
@Service
public class DefaultSendStep implements SendStep {

    private static final Logger log = LoggerFactory.getLogger(DefaultSendStep.class);
    private static final int MAX_FAILURE_REASON = 1000;
    /**
     * 초당 최대 발송 수 기본값. Resend 기본 한도는 팀당 초당 10요청(https://resend.com/docs/api-reference/rate-limit)이고,
     * 같은 팀의 다른 호출(인증 메일·운영자 알림)과 나눠 쓰므로 절반으로 여유를 둔다.
     */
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
    /** 메일 서비스 호출 사이 최소 간격. */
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

    /**
     * 설정 기본값(초당 {@value #DEFAULT_MAX_PER_SECOND}통, 429 재시도 {@value #DEFAULT_RATE_LIMIT_RETRIES}번)과
     * 실제 기다리는 도구.
     */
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
        // 행을 만들기 전에 내용을 만든다. 여기서 실패하면 아무 행도 만들지 않아 다시 실행할 수 있다.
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
            // 행을 "보내는 중"으로 바꾸기 전에 기다린다: 여기서 중단되면 이 행은 "대기"로 남는다.
            if (!pacer.awaitTurn()) {
                throw cancelled(run, sent, failed, skipped);
            }
            Recipient recipient;
            try {
                recipient = tx.execute(status -> claim(deliveryId));
            } catch (RuntimeException e) {
                // "보내는 중" 커밋 전 실패: 아직 보내지 않았으니 이 행만 실패로 둔다.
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
                // 429 뒤 기다리는 중 인터럽트: 이 행은 "보내는 중"으로 남아 다시 보내지 않는다(§2.4).
                throw cancelled(run, sent, failed, skipped);
            } catch (RuntimeException e) {
                if (Thread.currentThread().isInterrupted()) {
                    // 인터럽트를 HTTP 클라이언트가 오류로 바꿔 던졌을 수 있다. 실패로 기록하지 않는다(§2.3).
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

    /**
     * 메일 서비스를 부른다. 429면 기다린 뒤 같은 행을 다시 보낸다(최대 {@link #rateLimitRetries}번).
     * 마지막 429와 429가 아닌 예외는 그대로 던진다.
     *
     * @throws CancellationException 기다리는 중 인터럽트되면
     */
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

    /** 429 뒤 기다릴 시간: {@code Retry-After}, 없으면 1초, 10초보다 길면 10초. */
    static Duration retryWait(MailRateLimitedException e) {
        Duration wait = e.retryAfter().orElse(DEFAULT_RETRY_AFTER);
        if (wait.isNegative()) {
            return Duration.ZERO;
        }
        return wait.compareTo(MAX_RETRY_AFTER) > 0 ? MAX_RETRY_AFTER : wait;
    }

    /** 메일 서비스 호출 사이 간격을 지킨다. 한 번의 {@link #run} 안에서만 쓴다. */
    private final class Pacer {

        private long lastCallNanos;
        private boolean called;

        /** 직전 호출에서 {@link #callInterval}이 지날 때까지 기다린다. 인터럽트되면 false(인터럽트 표시는 다시 켬). */
        boolean awaitTurn() {
            if (!called) {
                return true;
            }
            long elapsed = pauser.nanoTime() - lastCallNanos;
            long remaining = callInterval.toNanos() - elapsed;
            return remaining <= 0 || pause(Duration.ofNanos(remaining));
        }

        /** 기다린다. 인터럽트되면 false(인터럽트 표시는 다시 켬). */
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

    /** 그날 발송 행이 없으면 대상을 고정해 한꺼번에 만든다. */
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
                            "select s from Subscriber s where s.status = :active order by s.id", Subscriber.class)
                    .setParameter("active", SubscriberStatus.ACTIVE)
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

    /**
     * "대기"인 행을 "보내는 중"으로 바꾸고 받는 사람을 읽는다. 행이 없거나(수신 거부로 삭제) 이미 대기가 아니면 null.
     * 갱신이 행을 잠그므로 커밋 전에는 수신 거부 삭제가 끼어들지 못한다.
     */
    private Recipient claim(long deliveryId) {
        int updated = em.createQuery("update Delivery d set d.status = :sending, d.sendingAt = :now"
                        + " where d.id = :id and d.status = :pending")
                .setParameter("sending", DeliveryStatus.SENDING)
                .setParameter("now", clock.instant())
                .setParameter("id", deliveryId)
                .setParameter("pending", DeliveryStatus.PENDING)
                .executeUpdate();
        if (updated == 0) {
            return null;
        }
        Object[] row = em.createQuery(
                        "select d.recipientKind, s.id, s.email, s.unsubscribeToken"
                                + " from Delivery d left join d.subscriber s where d.id = :id",
                        Object[].class)
                .setParameter("id", deliveryId)
                .getSingleResult();
        return new Recipient(row[0] == RecipientKind.OPERATOR, (Long) row[1], (String) row[2], (String) row[3]);
    }

    private void markSent(long deliveryId, String messageId) {
        try {
            tx.executeWithoutResult(status -> em.createQuery("update Delivery d set d.status = :sent,"
                            + " d.sentAt = :now, d.messageId = :messageId where d.id = :id")
                    .setParameter("sent", DeliveryStatus.SENT)
                    .setParameter("now", clock.instant())
                    .setParameter("messageId", messageId)
                    .setParameter("id", deliveryId)
                    .executeUpdate());
        } catch (RuntimeException e) {
            // 이미 보냈다. 행은 "보내는 중"으로 남아 다시 보내지 않는다.
            log.error("발송 행 {} 보냄 기록 실패: {}", deliveryId, LogSafe.describe(e));
        }
    }

    private void markFailed(long deliveryId, Recipient recipient, Exception cause) {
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

    /**
     * 실패 사유. 예외 메시지는 저장하지 않는다(이메일 주소가 들어 있을 수 있음, §4.3). {@link MailSendException}이면
     * 정기 메일·미리보기 메일의 고정 문구 + 예외 클래스 이름 사슬, 그 밖의 예외는 클래스 이름 사슬만 남긴다(§2.4).
     * 예: {@code 정기 메일을 보내지 못했습니다. (MailRateLimitedException ← HttpClientErrorException)}
     */
    static String failureReason(boolean operator, Throwable e) {
        String fixed = operator ? DailyMailService.PREVIEW_FAILURE : DailyMailService.DAILY_FAILURE;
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
