package com.gitjoop.core.subscription;

import com.gitjoop.core.config.CoreConfiguration;
import com.gitjoop.core.config.GitjoopProperties;
import com.gitjoop.core.log.LogSafe;
import com.gitjoop.core.port.VerificationMailPort;
import com.gitjoop.core.view.SubscribeError;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.EnumSet;
import java.util.Optional;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * 구독 도메인: 신청·인증·수신 거부·정리 (F-001~F-005, F-008, F-010, F-027, DEC-15, DEC-16).
 *
 * <ul>
 *   <li>시각은 주입된 {@link Clock}에서만 읽는다. "하루"는 {@link CoreConfiguration#ZONE}(Asia/Seoul) 날짜다.</li>
 *   <li>인증 토큰은 해시만 저장하고, 원래 토큰은 인증 메일 주소에만 담는다. 행마다 토큰은 1개라서
 *       새로 발급하면 이전 토큰은 자동으로 무효가 된다 (F-004).</li>
 *   <li>인증 메일은 DB 변경을 커밋한 뒤 {@link VerificationMailExecutor}로 비동기로 보낸다. 신청은 발송을
 *       기다리지 않고, 발송에서 나는 모든 예외는 로그로만 남아 신청 결과에 영향이 없다 (F-002, 02-architecture.md §4.4).</li>
 *   <li>로그에는 이메일 대신 구독자 ID만 쓰고, 예외는 클래스 이름 사슬({@link LogSafe#describe})만 남긴다
 *       (02-architecture.md §4.3).</li>
 * </ul>
 */
@Service
public class SubscriptionService {

    private static final Logger log = LoggerFactory.getLogger(SubscriptionService.class);

    private final SubscriberRepository subscribers;
    private final VerificationMailPort verificationMail;
    private final VerificationMailExecutor mailExecutor;
    private final TransactionTemplate tx;
    /** 신청 처리용. 바깥 트랜잭션과 따로 커밋해야 동시 신청 재시도가 동작한다 (02-architecture.md §4.4, BE-021). */
    private final TransactionTemplate subscribeTx;
    private final Clock clock;
    private final String publicBaseUrl;
    private final Duration verificationTtl;
    private final int dailyVerificationMailLimit;

    /** {@code VerificationMailPort} 구현은 mail 모듈(BE-008)이 만든다. 빈이 없으면 앱이 시작되지 않는다. */
    public SubscriptionService(SubscriberRepository subscribers,
                               VerificationMailPort verificationMail,
                               VerificationMailExecutor mailExecutor,
                               PlatformTransactionManager transactionManager,
                               Clock clock,
                               GitjoopProperties properties) {
        this.subscribers = subscribers;
        this.verificationMail = verificationMail;
        this.mailExecutor = mailExecutor;
        this.tx = new TransactionTemplate(transactionManager);
        this.subscribeTx = new TransactionTemplate(transactionManager);
        this.subscribeTx.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        this.clock = clock;
        this.publicBaseUrl = properties.publicBaseUrl();
        this.verificationTtl = properties.subscription().verificationTtl();
        this.dailyVerificationMailLimit = properties.subscription().dailyVerificationMailLimit();
    }

    // ── 신청 ─────────────────────────────────────────────────────────

    /**
     * 구독 신청 (F-001, F-002, F-004, F-010, F-027).
     *
     * <ul>
     *   <li>형식 오류는 {@code INVALID_EMAIL}, 동의 없음은 {@code CONSENT_REQUIRED}. 둘 다면 둘 다 돌려주고 아무것도 저장하지 않는다.</li>
     *   <li>새 주소: 인증 대기 행을 만들고(동의 일시 저장) 인증 메일을 보낸다.</li>
     *   <li>인증 대기: 새 토큰을 발급해(이전 토큰 무효) 인증 메일을 보내고, 동의 일시를 이번 신청 시각으로 바꾼다.</li>
     *   <li>이미 구독: 아무것도 바꾸지 않고 메일도 보내지 않는다.</li>
     *   <li>오늘 이 주소로 인증 메일을 이미 한도만큼 보냄: 아무것도 바꾸지 않고(이전 토큰 유효) 메일도 보내지 않는다.</li>
     * </ul>
     * 위 네 경우는 모두 {@link SubscribeResult#accepted()}다.
     */
    public SubscribeResult subscribe(String email, boolean consent) {
        Set<SubscribeError> errors = EnumSet.noneOf(SubscribeError.class);
        Optional<String> normalized = EmailAddress.normalize(email);
        if (normalized.isEmpty()) {
            errors.add(SubscribeError.INVALID_EMAIL);
        }
        if (!consent) {
            errors.add(SubscribeError.CONSENT_REQUIRED);
        }
        if (!errors.isEmpty()) {
            return SubscribeResult.rejected(errors);
        }

        Optional<OutgoingMail> outgoing = prepareWithRetry(normalized.get());
        outgoing.ifPresent(this::dispatchAfterCommit);
        return SubscribeResult.accepted();
    }

    /**
     * 같은 새 주소로 동시에 신청해 유일 제약에 걸리면, 상대가 만든 행을 기준으로 한 번 더 처리한다.
     * 재시도도 유일 제약에 걸리면 신청은 "받아들임"으로 끝내고 메일은 보내지 않는다 (F-002, 02-architecture.md §4.3).
     * 이 예외 메시지에는 주소({@code Key (email)=(…)})가 들어 있으므로 클래스 이름 사슬만 남긴다.
     * 트랜잭션은 {@code REQUIRES_NEW}라서 바깥 트랜잭션 안에서 불려도 첫 시도의 실패가 재시도를 막지 않는다.
     */
    private Optional<OutgoingMail> prepareWithRetry(String email) {
        try {
            return subscribeTx.execute(status -> prepare(email));
        } catch (DataIntegrityViolationException first) {
            log.debug("동시 신청으로 유일 제약에 걸려 다시 처리함: {}", LogSafe.describe(first));
        }
        try {
            return subscribeTx.execute(status -> prepare(email));
        } catch (DataIntegrityViolationException second) {
            log.warn("동시 신청 재시도도 유일 제약에 걸려 메일 없이 받아들임: {}", LogSafe.describe(second));
            return Optional.empty();
        }
    }

    private Optional<OutgoingMail> prepare(String email) {
        Instant now = clock.instant();
        Optional<Subscriber> found = subscribers.findForUpdateByEmail(email);
        if (found.isEmpty()) {
            Subscriber created = new Subscriber(email, Tokens.newToken(), now);
            String token = issueVerificationToken(created, now);
            subscribers.saveAndFlush(created);
            return Optional.of(new OutgoingMail(created.getId(), email, token));
        }

        Subscriber subscriber = found.get();
        if (subscriber.getStatus() == SubscriberStatus.ACTIVE) {
            return Optional.empty();
        }
        if (sentToday(subscriber, now) >= dailyVerificationMailLimit) {
            log.info("인증 메일 하루 한도 초과로 보내지 않음: subscriberId={}", subscriber.getId());
            return Optional.empty();
        }
        subscriber.setConsentedAt(now);
        String token = issueVerificationToken(subscriber, now);
        return Optional.of(new OutgoingMail(subscriber.getId(), email, token));
    }

    private int sentToday(Subscriber subscriber, Instant now) {
        return today(now).equals(subscriber.getVerificationMailDate()) ? subscriber.getVerificationMailCount() : 0;
    }

    /** 새 인증 토큰을 발급하고 오늘 보낸 인증 메일 수를 1 늘린다. 원래 토큰을 돌려준다. */
    private String issueVerificationToken(Subscriber subscriber, Instant now) {
        String token = Tokens.newToken();
        int sent = sentToday(subscriber, now);
        subscriber.setVerificationTokenHash(Tokens.hash(token));
        subscriber.setVerificationExpiresAt(now.plus(verificationTtl));
        subscriber.setVerificationMailDate(today(now));
        subscriber.setVerificationMailCount(sent + 1);
        return token;
    }

    /**
     * 인증 메일 발송을 실행기에 맡긴다. 바깥 트랜잭션 안에서 불렸으면 그 트랜잭션이 커밋된 뒤에 맡긴다.
     * 실행기가 작업을 받지 못해도(예외) 신청 결과는 바꾸지 않는다.
     */
    private void dispatchAfterCommit(OutgoingMail mail) {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    dispatch(mail);
                }
            });
        } else {
            dispatch(mail);
        }
    }

    private void dispatch(OutgoingMail mail) {
        try {
            mailExecutor.execute(() -> send(mail));
        } catch (Exception e) {
            log.warn("인증 메일 발송 작업을 맡기지 못함: subscriberId={}, error={}",
                    mail.subscriberId(), LogSafe.describe(e));
        }
    }

    /**
     * 실행기 스레드에서 인증 메일을 보낸다. 포트가 어떤 예외를 던져도 잡아서 구독자 ID만 로그로 남긴다
     * (F-002, 02-architecture.md §4.3·§4.4). 예외 메시지·스택에는 주소가 들어 있을 수 있어 남기지 않는다.
     * 다시 신청하면 새 메일을 보낸다.
     */
    private void send(OutgoingMail mail) {
        String verifyUrl = publicBaseUrl + "/subscribe/verify?token=" + mail.token();
        try {
            verificationMail.sendVerificationMail(mail.email(), verifyUrl);
        } catch (Exception e) {
            log.warn("인증 메일 발송 실패: subscriberId={}, error={}", mail.subscriberId(), LogSafe.describe(e));
        }
    }

    private record OutgoingMail(Long subscriberId, String email, String token) {}

    // ── 인증 ─────────────────────────────────────────────────────────

    /**
     * 인증 링크 확인(GET). 상태를 바꾸지 않는다 (F-003).
     * 발급 후 인증 만료 시간(기본 24시간)이 지났거나, 더 새 토큰이 발급됐거나, 모르는 토큰이면 {@code INVALID}.
     */
    public VerificationCheck checkVerification(String token) {
        if (isBlank(token)) {
            return VerificationCheck.INVALID;
        }
        Instant now = clock.instant();
        return subscribers.findByVerificationTokenHash(Tokens.hash(token))
                .filter(s -> isUnexpired(s, now))
                .map(s -> VerificationCheck.VALID)
                .orElse(VerificationCheck.INVALID);
    }

    /**
     * 구독 확정(POST) (F-003). 유효한 토큰이면 구독을 활성화한다.
     * 이미 활성인 구독자의 아직 만료되지 않은 토큰이면 그대로 {@code ACTIVATED}(활성 일시는 바꾸지 않음).
     */
    public ActivationResult activate(String token) {
        if (isBlank(token)) {
            return ActivationResult.INVALID;
        }
        String hash = Tokens.hash(token);
        return tx.execute(status -> {
            Instant now = clock.instant();
            Optional<Subscriber> found = subscribers.findForUpdateByVerificationTokenHash(hash)
                    .filter(s -> isUnexpired(s, now));
            if (found.isEmpty()) {
                return ActivationResult.INVALID;
            }
            Subscriber subscriber = found.get();
            if (subscriber.getStatus() != SubscriberStatus.ACTIVE) {
                subscriber.setStatus(SubscriberStatus.ACTIVE);
                subscriber.setActivatedAt(now);
                log.info("구독 활성화: subscriberId={}", subscriber.getId());
            }
            return ActivationResult.ACTIVATED;
        });
    }

    /** 만료 시각이 지나면 만료다. 만료 시각 그 순간까지는 유효하다. */
    private static boolean isUnexpired(Subscriber subscriber, Instant now) {
        Instant expiresAt = subscriber.getVerificationExpiresAt();
        return expiresAt != null && !now.isAfter(expiresAt);
    }

    // ── 수신 거부 ────────────────────────────────────────────────────

    /** 수신 거부 확인 화면(W6)을 보여줄지: 이 수신 거부 토큰의 구독자가 있는가. */
    public boolean hasSubscriberFor(String unsubscribeToken) {
        return !isBlank(unsubscribeToken) && subscribers.existsByUnsubscribeToken(unsubscribeToken);
    }

    /**
     * 수신 거부 (F-008, F-009, DEC-15). 토큰의 구독자 행과 그 발송 행을 삭제한다.
     * 모르는 토큰이어도 예외 없이 같은 결과로 끝난다. 로그에는 지운 구독자 ID만 남긴다(이메일·토큰은 남기지 않음).
     */
    public void unsubscribe(String unsubscribeToken) {
        if (isBlank(unsubscribeToken)) {
            return;
        }
        Optional<Long> deletedId = tx.execute(status -> subscribers.findByUnsubscribeToken(unsubscribeToken)
                .map(subscriber -> {
                    Long id = subscriber.getId();
                    return subscribers.deleteByUnsubscribeToken(unsubscribeToken) > 0 ? id : null;
                }));
        if (deletedId != null) {
            deletedId.ifPresent(id -> log.info("수신 거부로 구독자 삭제: subscriberId={}", id));
        }
    }

    // ── 정리 ─────────────────────────────────────────────────────────

    /**
     * 미인증 신청 정리 (F-005). 마지막으로 발급한 인증 토큰이 만료된(발급 후 24시간이 지난) 인증 대기 행을 지운다.
     * 활성 구독자는 지우지 않는다. 스케줄은 BE-012가 건다.
     *
     * @return 지운 행 수
     */
    public int deleteExpiredPending() {
        Integer deleted = tx.execute(status -> subscribers.deleteExpiredPending(clock.instant()));
        int count = deleted == null ? 0 : deleted;
        if (count > 0) {
            log.info("만료된 미인증 신청 {}건 삭제", count);
        } else {
            log.debug("만료된 미인증 신청 없음");
        }
        return count;
    }

    private LocalDate today(Instant now) {
        return LocalDate.ofInstant(now, CoreConfiguration.ZONE);
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }
}
