package com.gitjoop.core.subscription;

import com.gitjoop.core.config.CoreConfiguration;
import com.gitjoop.core.config.GitjoopProperties;
import com.gitjoop.core.log.LogSafe;
import com.gitjoop.core.ops.DailyOpsStats;
import com.gitjoop.core.port.VerificationMailPort;
import com.gitjoop.core.port.WelcomeMailPort;
import com.gitjoop.core.run.DailyRun;
import com.gitjoop.core.run.DailyRunRepository;
import com.gitjoop.core.view.SubscribeError;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.EnumSet;
import java.util.Optional;
import java.util.Set;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

@Service
public class SubscriptionService {

    private static final Logger log = LoggerFactory.getLogger(SubscriptionService.class);

    private final SubscriberRepository subscribers;
    private final VerificationMailPort verificationMail;
    private final WelcomeMailPort welcomeMail;
    private final DailyRunRepository runs;
    private final VerificationMailExecutor mailExecutor;
    private final DailyOpsStats opsStats;
    private final TransactionTemplate tx;
    private final TransactionTemplate subscribeTx;

    private final Clock clock;
    private final String publicBaseUrl;
    private final Duration verificationTtl;
    private final int dailyVerificationMailLimit;

    public SubscriptionService(
            SubscriberRepository subscribers,
            VerificationMailPort verificationMail,
            WelcomeMailPort welcomeMail,
            DailyRunRepository runs,
            VerificationMailExecutor mailExecutor,
            DailyOpsStats opsStats,
            PlatformTransactionManager transactionManager,
            Clock clock,
            GitjoopProperties properties) {
        this.subscribers = subscribers;
        this.verificationMail = verificationMail;
        this.welcomeMail = welcomeMail;
        this.runs = runs;
        this.mailExecutor = mailExecutor;
        this.opsStats = opsStats;
        this.tx = new TransactionTemplate(transactionManager);
        this.subscribeTx = new TransactionTemplate(transactionManager);
        this.subscribeTx.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        this.clock = clock;
        this.publicBaseUrl = properties.publicBaseUrl();
        this.verificationTtl = properties.subscription().verificationTtl();
        this.dailyVerificationMailLimit = properties.subscription().dailyVerificationMailLimit();
    }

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

    private String issueVerificationToken(Subscriber subscriber, Instant now) {
        String token = Tokens.newToken();
        int sent = sentToday(subscriber, now);
        subscriber.setVerificationTokenHash(Tokens.hash(token));
        subscriber.setVerificationExpiresAt(now.plus(verificationTtl));
        subscriber.setVerificationMailDate(today(now));
        subscriber.setVerificationMailCount(sent + 1);
        return token;
    }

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
        } catch (RuntimeException e) {
            log.warn("인증 메일 발송 작업을 맡기지 못함: subscriberId={}, error={}", mail.subscriberId(), LogSafe.describe(e));
        }
    }

    private void send(OutgoingMail mail) {
        String verifyUrl = publicBaseUrl + "/subscribe/verify?token=" + mail.token();
        try {
            verificationMail.sendVerificationMail(mail.email(), verifyUrl);
        } catch (RuntimeException e) {
            log.warn("인증 메일 발송 실패: subscriberId={}, error={}", mail.subscriberId(), LogSafe.describe(e));
        }
    }

    private record OutgoingMail(@Nullable Long subscriberId, String email, String token) {}

    public VerificationCheck checkVerification(String token) {
        if (isBlank(token)) {
            return VerificationCheck.INVALID;
        }
        Instant now = clock.instant();
        return subscribers
                .findByVerificationTokenHash(Tokens.hash(token))
                .filter(s -> isUnexpired(s, now))
                .map(s -> VerificationCheck.VALID)
                .orElse(VerificationCheck.INVALID);
    }

    public ActivationResult activate(String token) {
        if (isBlank(token)) {
            return ActivationResult.INVALID;
        }
        String hash = Tokens.hash(token);
        Activation activation = tx.execute(status -> {
            Instant now = clock.instant();
            Optional<Subscriber> found =
                    subscribers.findForUpdateByVerificationTokenHash(hash).filter(s -> isUnexpired(s, now));
            if (found.isEmpty()) {
                return new Activation(ActivationResult.INVALID, null);
            }
            Subscriber subscriber = found.get();
            if (subscriber.getStatus() == SubscriberStatus.ACTIVE) {
                return new Activation(ActivationResult.ACTIVATED, null);
            }
            subscriber.setStatus(SubscriberStatus.ACTIVE);
            subscriber.setActivatedAt(now);
            Optional<DailyRun> latest = runs.findLatestPublic();
            subscriber.setWelcomeRunId(latest.map(DailyRun::getId).orElse(null));
            log.info("구독 활성화: subscriberId={}", subscriber.getId());
            WelcomeMail welcome = new WelcomeMail(
                    subscriber.getId(),
                    subscriber.getEmail(),
                    subscriber.getUnsubscribeToken(),
                    latest.map(DailyRun::getRunDate).orElse(null));
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    dispatchWelcome(welcome);
                }
            });
            return new Activation(ActivationResult.ACTIVATED, now);
        });
        if (activation.newlyActivatedAt() != null) {
            opsStats.subscriberActivated(activation.newlyActivatedAt());
        }
        return activation.result();
    }

    private record Activation(
            ActivationResult result, @Nullable Instant newlyActivatedAt) {}

    private void dispatchWelcome(WelcomeMail mail) {
        try {
            mailExecutor.execute(() -> sendWelcome(mail));
        } catch (RuntimeException e) {
            log.warn("환영 메일 발송 작업을 맡기지 못함: subscriberId={}, error={}", mail.subscriberId(), LogSafe.describe(e));
        }
    }

    private void sendWelcome(WelcomeMail mail) {
        try {
            welcomeMail.sendWelcomeMail(mail.email(), mail.unsubscribeToken(), mail.digestDate());
        } catch (RuntimeException e) {
            log.warn("환영 메일 발송 실패: subscriberId={}, error={}", mail.subscriberId(), LogSafe.describe(e));
        }
    }

    private record WelcomeMail(
            @Nullable Long subscriberId,
            String email,
            String unsubscribeToken,
            @Nullable LocalDate digestDate) {}

    private static boolean isUnexpired(Subscriber subscriber, Instant now) {
        Instant expiresAt = subscriber.getVerificationExpiresAt();
        return expiresAt != null && !now.isAfter(expiresAt);
    }

    public boolean hasSubscriberFor(String unsubscribeToken) {
        return canBeStoredToken(unsubscribeToken) && subscribers.existsByUnsubscribeToken(unsubscribeToken);
    }

    public void unsubscribe(String unsubscribeToken) {
        if (!canBeStoredToken(unsubscribeToken)) {
            return;
        }
        Instant now = clock.instant();
        Optional<Subscriber> deleted = tx.execute(status -> subscribers
                .findByUnsubscribeToken(unsubscribeToken)
                .filter(subscriber -> subscribers.deleteByUnsubscribeToken(unsubscribeToken) > 0));
        deleted.ifPresent(subscriber -> {
            log.info("수신 거부로 구독자 삭제: subscriberId={}", subscriber.getId());
            if (subscriber.getStatus() == SubscriberStatus.ACTIVE) {
                opsStats.activeSubscriberDeleted(now);
            }
        });
    }

    public int deleteExpiredPending() {
        Integer deleted = tx.execute(status -> subscribers.deleteExpired(SubscriberStatus.PENDING, clock.instant()));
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

    private static boolean canBeStoredToken(String token) {
        return !isBlank(token) && token.indexOf('\0') < 0;
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }
}
