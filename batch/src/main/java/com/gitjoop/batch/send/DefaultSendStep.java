package com.gitjoop.batch.send;

import com.gitjoop.core.delivery.Delivery;
import com.gitjoop.core.delivery.DeliveryStatus;
import com.gitjoop.core.delivery.RecipientKind;
import com.gitjoop.core.run.DailyRun;
import com.gitjoop.core.run.DailyRunRepository;
import com.gitjoop.core.subscription.Subscriber;
import com.gitjoop.core.subscription.SubscriberStatus;
import com.gitjoop.core.view.DigestView;
import com.gitjoop.core.view.digest.DigestService;
import com.gitjoop.mail.send.DailyMailService;
import com.gitjoop.mail.send.MailSendException;
import com.gitjoop.mail.send.MailSendResult;
import jakarta.persistence.EntityManager;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CancellationException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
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
 *   <li><b>중단</b>: 스레드가 인터럽트되면(앱 종료 등) 다음 행으로 넘어가지 않고 남은 "대기" 행을 그대로 둔 채
 *       {@link CancellationException}을 던진다(§2.3 단계 도중 중단).</li>
 * </ol>
 * 로그·실패 사유에는 이메일 주소를 남기지 않는다(§4.3). {@code daily_run.status}는 바꾸지 않는다(BE-012).
 */
@Service
public class DefaultSendStep implements SendStep {

    private static final Logger log = LoggerFactory.getLogger(DefaultSendStep.class);
    private static final int MAX_FAILURE_REASON = 1000;

    private final DailyRunRepository runs;
    private final DigestService digests;
    private final DailyMailService mail;
    private final EntityManager em;
    private final Clock clock;
    private final TransactionTemplate tx;

    public DefaultSendStep(DailyRunRepository runs, DigestService digests, DailyMailService mail, EntityManager em,
            Clock clock, PlatformTransactionManager transactionManager) {
        this.runs = runs;
        this.digests = digests;
        this.mail = mail;
        this.em = em;
        this.clock = clock;
        this.tx = new TransactionTemplate(transactionManager);
        this.tx.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    @Override
    public Result run(long runId) {
        DailyRun run = runs.findById(runId)
                .orElseThrow(() -> new IllegalStateException("daily_run이 없다: " + runId));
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
        for (Long deliveryId : pending) {
            if (Thread.currentThread().isInterrupted()) {
                log.warn("{} 발송 중단(인터럽트): 보냄 {}, 실패 {}, 빠짐 {}, 남은 대기 행은 그대로 둔다", run.getRunDate(), sent,
                        failed, skipped);
                throw new CancellationException("발송 단계가 인터럽트되어 중단됨: " + run.getRunDate());
            }
            Recipient recipient;
            try {
                recipient = tx.execute(status -> claim(deliveryId));
            } catch (Exception e) {
                // "보내는 중" 커밋 전 실패: 아직 보내지 않았으니 이 행만 실패로 둔다.
                log.warn("{} 발송 행 {} 준비 실패: {}", run.getRunDate(), deliveryId, describe(e));
                markFailed(deliveryId, e);
                failed++;
                continue;
            }
            if (recipient == null) {
                skipped++;
                continue;
            }
            MailSendResult result;
            try {
                result = recipient.operator()
                        ? mail.sendPreview(digest)
                        : mail.sendToSubscriber(digest, recipient.email(), recipient.unsubscribeToken());
            } catch (Exception e) {
                log.warn("{} 발송 실패: 발송 행 {}, 구독자 {}: {}", run.getRunDate(), deliveryId,
                        recipient.subscriberIdForLog(), describe(e));
                markFailed(deliveryId, e);
                failed++;
                continue;
            }
            markSent(deliveryId, result == null ? null : result.messageId());
            sent++;
        }
        log.info("{} 발송 끝: 보냄 {}, 실패 {}, 빠짐 {} (미리보기 {})", run.getRunDate(), sent, failed, skipped,
                run.getPreview());
        return new Result(sent, failed, skipped);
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
        return em.createQuery("select d.id from Delivery d where d.run.id = :runId and d.status = :pending"
                        + " order by d.id", Long.class)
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
        Object[] row = em.createQuery("select d.recipientKind, s.id, s.email, s.unsubscribeToken"
                        + " from Delivery d left join d.subscriber s where d.id = :id", Object[].class)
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
        } catch (Exception e) {
            // 이미 보냈다. 행은 "보내는 중"으로 남아 다시 보내지 않는다.
            log.error("발송 행 {} 보냄 기록 실패: {}", deliveryId, describe(e));
        }
    }

    private void markFailed(long deliveryId, Exception cause) {
        try {
            tx.executeWithoutResult(status -> em.createQuery("update Delivery d set d.status = :failed,"
                            + " d.failureReason = :reason where d.id = :id")
                    .setParameter("failed", DeliveryStatus.FAILED)
                    .setParameter("reason", failureReason(cause))
                    .setParameter("id", deliveryId)
                    .executeUpdate());
        } catch (Exception e) {
            log.error("발송 행 {} 실패 기록 실패: {}", deliveryId, describe(e));
        }
    }

    /**
     * 실패 사유. 메일 서비스의 {@link MailSendException} 문구는 우리가 정한 고정 문구라 그대로 쓰고, 그 밖의 예외
     * 메시지는 이메일 주소가 들어 있을 수 있어 예외 클래스 이름만 남긴다(§4.3).
     */
    static String failureReason(Throwable e) {
        String reason = e instanceof MailSendException ? e.getMessage() + " (" + describe(e) + ")" : describe(e);
        return reason.length() > MAX_FAILURE_REASON ? reason.substring(0, MAX_FAILURE_REASON) : reason;
    }

    /** 예외 클래스 이름 사슬. 예: {@code MailSendException ← IllegalStateException}. 메시지는 넣지 않는다. */
    static String describe(Throwable e) {
        StringBuilder sb = new StringBuilder();
        int depth = 0;
        for (Throwable t = e; t != null && depth < 5; t = t.getCause() == t ? null : t.getCause(), depth++) {
            if (!sb.isEmpty()) {
                sb.append(" ← ");
            }
            sb.append(t.getClass().getSimpleName());
        }
        return sb.toString();
    }

    private record Recipient(boolean operator, Long subscriberId, String email, String unsubscribeToken) {

        Object subscriberIdForLog() {
            return operator ? "운영자" : subscriberId;
        }
    }
}
