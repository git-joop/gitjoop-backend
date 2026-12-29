package com.gitjoop.core.inquiry;

import com.gitjoop.core.config.CoreConfiguration;
import com.gitjoop.core.log.LogSafe;
import com.gitjoop.core.port.AlertType;
import com.gitjoop.core.port.OperatorAlertPort;
import com.gitjoop.core.view.InquiryError;
import com.gitjoop.core.view.InquiryForm;
import com.gitjoop.core.view.InquiryKind;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Optional;
import java.util.concurrent.locks.ReentrantLock;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

@Service
public class InquiryService {

    static final int MAX_CONTENT_LENGTH = 1_000;
    static final Duration RECENT = Duration.ofMinutes(10);
    static final int RECENT_LIMIT = 10;
    static final int DAILY_LIMIT = 100;
    static final int RETENTION_YEARS = 1;

    private static final Logger log = LoggerFactory.getLogger(InquiryService.class);

    private final InquiryRepository inquiries;
    private final OperatorAlertPort alerts;
    private final InquiryAlertExecutor alertExecutor;
    private final Clock clock;
    private final TransactionTemplate tx;
    private final ReentrantLock receiving = new ReentrantLock();

    public InquiryService(
            InquiryRepository inquiries,
            OperatorAlertPort alerts,
            InquiryAlertExecutor alertExecutor,
            PlatformTransactionManager transactionManager,
            Clock clock) {
        this.inquiries = inquiries;
        this.alerts = alerts;
        this.alertExecutor = alertExecutor;
        this.clock = clock;
        this.tx = new TransactionTemplate(transactionManager);
        this.tx.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    public Optional<InquiryForm> receive(
            @Nullable String kindValue, @Nullable String typedContent, @Nullable String website) {
        if (website != null && !website.isEmpty()) {
            return Optional.empty();
        }
        InquiryKind kind = InquiryKind.fromValue(kindValue);
        String typed = typedContent == null ? "" : typedContent;
        String content = clean(typed);
        InquiryError error = contentError(content);
        if (error == null) {
            Outcome outcome = storeOneAtATime(kind, content);
            if (outcome.saved() != null) {
                dispatchAlert(outcome.saved());
            }
            error = outcome.error();
        }
        return error == null ? Optional.empty() : Optional.of(InquiryForm.of(kind, typed, error));
    }

    private static String clean(String typed) {
        return typed.replace("\r\n", "\n").replace('\r', '\n').replace("\0", "").strip();
    }

    private static @Nullable InquiryError contentError(String content) {
        if (content.isEmpty()) {
            return InquiryError.EMPTY;
        }
        return content.length() > MAX_CONTENT_LENGTH ? InquiryError.TOO_LONG : null;
    }

    private Outcome storeOneAtATime(InquiryKind kind, String content) {
        receiving.lock();
        try {
            return tx.execute(status -> store(kind, content));
        } finally {
            receiving.unlock();
        }
    }

    private Outcome store(InquiryKind kind, String content) {
        Instant now = clock.instant();
        Instant recent = now.minus(RECENT);
        if (inquiries.existsByKindAndContentAndReceivedAtAfter(kind, content, recent)) {
            return new Outcome(null, null);
        }
        Instant startOfDay = dateOf(now).atStartOfDay(CoreConfiguration.ZONE).toInstant();
        if (inquiries.countByReceivedAtAfter(recent) >= RECENT_LIMIT
                || inquiries.countByReceivedAtGreaterThanEqual(startOfDay) >= DAILY_LIMIT) {
            return new Outcome(InquiryError.LIMIT, null);
        }
        Inquiry saved = inquiries.saveAndFlush(new Inquiry(kind, content, now));
        return new Outcome(null, new Saved(saved.getId(), kind, dateOf(now)));
    }

    private record Outcome(
            @Nullable InquiryError error, @Nullable Saved saved) {}

    private record Saved(@Nullable Long id, InquiryKind kind, LocalDate date) {}

    private void dispatchAlert(Saved saved) {
        try {
            alertExecutor.execute(() -> sendAlert(saved));
        } catch (RuntimeException e) {
            log.warn("새 문의 알림을 맡기지 못함: inquiryId={}, error={}", saved.id(), LogSafe.describe(e));
        }
    }

    private void sendAlert(Saved saved) {
        String message = "문의 %d번, %s".formatted(saved.id(), saved.kind().label());
        try {
            alerts.sendAlert(AlertType.INQUIRY_RECEIVED, saved.date(), message);
        } catch (RuntimeException e) {
            log.warn("새 문의 알림 실패: inquiryId={}, error={}", saved.id(), LogSafe.describe(e));
        }
    }

    public int deleteExpired() {
        Instant before = clock.instant()
                .atZone(CoreConfiguration.ZONE)
                .minusYears(RETENTION_YEARS)
                .toInstant();
        Integer deleted = tx.execute(status -> inquiries.deleteReceivedBefore(before));
        int count = deleted == null ? 0 : deleted;
        if (count > 0) {
            log.info("1년 지난 문의 {}건 삭제", count);
        } else {
            log.debug("1년 지난 문의 없음");
        }
        return count;
    }

    private static LocalDate dateOf(Instant instant) {
        return LocalDate.ofInstant(instant, CoreConfiguration.ZONE);
    }
}
