package com.gitjoop.mail.bounce;

import com.gitjoop.core.config.GitjoopProperties;
import com.gitjoop.core.delivery.Delivery;
import com.gitjoop.core.delivery.DeliveryRepository;
import com.gitjoop.core.ops.DailyOpsStats;
import com.gitjoop.core.subscription.Subscriber;
import com.gitjoop.core.subscription.SubscriberRepository;
import com.gitjoop.core.subscription.SubscriberStatus;
import com.gitjoop.core.webhook.ProcessedWebhookEvent;
import com.gitjoop.core.webhook.ProcessedWebhookEventRepository;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeFormatterBuilder;
import java.time.format.DateTimeParseException;
import java.util.Locale;
import java.util.Optional;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

@Service
public class BounceService {

    static final String BOUNCED = "email.bounced";
    static final String COMPLAINED = "email.complained";
    static final String DELIVERED = "email.delivered";
    static final String PERMANENT = "Permanent";
    static final String TRANSIENT = "Transient";

    private static final Logger log = LoggerFactory.getLogger(BounceService.class);
    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final int MAX_TYPE_LENGTH = 100;
    private static final DateTimeFormatter RESEND_TIME = new DateTimeFormatterBuilder()
            .append(DateTimeFormatter.ISO_LOCAL_DATE_TIME)
            .appendPattern("[XXX][XX][X]")
            .toFormatter(Locale.ROOT);

    private final ProcessedWebhookEventRepository processed;
    private final DeliveryRepository deliveries;
    private final SubscriberRepository subscribers;
    private final EntityManager entityManager;
    private final DailyOpsStats opsStats;
    private final TransactionTemplate tx;
    private final Clock clock;
    private final int softBounceThreshold;

    public BounceService(
            ProcessedWebhookEventRepository processed,
            DeliveryRepository deliveries,
            SubscriberRepository subscribers,
            EntityManager entityManager,
            DailyOpsStats opsStats,
            PlatformTransactionManager transactionManager,
            Clock clock,
            GitjoopProperties properties) {
        this.processed = processed;
        this.deliveries = deliveries;
        this.subscribers = subscribers;
        this.entityManager = entityManager;
        this.opsStats = opsStats;
        this.tx = new TransactionTemplate(transactionManager);
        this.clock = clock;
        this.softBounceThreshold = properties.bounce().softBounceDeleteThreshold();
    }

    public WebhookResult handle(String eventId, String body) {
        Event event = parse(body);
        Handled handled = handleOnce(eventId, event);
        if (handled.activeDeletedAt() != null) {
            opsStats.activeSubscriberDeleted(handled.activeDeletedAt());
        }
        return handled.result();
    }

    private Handled handleOnce(String eventId, Event event) {
        try {
            return tx.execute(status -> process(eventId, event));
        } catch (RuntimeException e) {
            boolean duplicate;
            try {
                duplicate = processed.existsById(eventId);
            } catch (RuntimeException lookupFailure) {
                e.addSuppressed(lookupFailure);
                throw e;
            }
            if (duplicate) {
                log.info("반송 웹훅 이벤트 중복(동시 요청): {}", eventId);
                return Handled.of(WebhookResult.DUPLICATE);
            }
            throw e;
        }
    }

    private Handled process(String eventId, Event event) {
        if (processed.existsById(eventId)) {
            log.info("반송 웹훅 이벤트 중복: {} ({})", eventId, event.type());
            return Handled.of(WebhookResult.DUPLICATE);
        }
        entityManager.persist(new ProcessedWebhookEvent(eventId, event.type(), clock.instant()));
        entityManager.flush();

        Handled handled = switch (event.kind()) {
            case HARD -> deleteNow(event);
            case SOFT -> countSoftBounce(event);
            case DELIVERED -> resetStreak(event);
            case OTHER -> Handled.of(WebhookResult.RECORDED);
        };
        log.info("반송 웹훅 처리: {} {} → {}", eventId, event.type(), handled.result());
        return handled;
    }

    private Handled deleteNow(Event event) {
        Optional<Delivery> row = findDelivery(event);
        if (row.isPresent()) {
            return row.flatMap(this::sentTo)
                    .map(SentTo::subscriberId)
                    .flatMap(this::lock)
                    .map(this::delete)
                    .orElse(Handled.of(WebhookResult.RECORDED));
        }
        Optional<Subscriber> found = event.to()
                .flatMap(subscribers::findByEmail)
                .map(Subscriber::getId)
                .flatMap(this::lock);
        if (found.isEmpty()) {
            return Handled.of(WebhookResult.RECORDED);
        }
        Subscriber subscriber = found.get();
        if (event.createdAt()
                .filter(at -> at.isBefore(subscriber.getCreatedAt()))
                .isPresent()) {
            log.info("다시 구독하기 전의 영구 반송이라 삭제하지 않음: subscriberId={}", subscriber.getId());
            return Handled.of(WebhookResult.RECORDED);
        }
        return delete(subscriber);
    }

    private Handled countSoftBounce(Event event) {
        Optional<SentTo> sent = sentDay(event);
        if (sent.isEmpty()) {
            return Handled.of(WebhookResult.RECORDED);
        }
        Optional<Subscriber> found = lock(sent.get().subscriberId());
        if (found.isEmpty()) {
            return Handled.of(WebhookResult.RECORDED);
        }
        Subscriber subscriber = found.get();
        LocalDate day = sent.get().day();
        LocalDate last = subscriber.getLastSoftBounceDate();
        if (last != null && !day.isAfter(last)) {
            return Handled.of(WebhookResult.RECORDED);
        }
        int streak = subscriber.getSoftBounceStreak() + 1;
        if (streak >= softBounceThreshold) {
            return delete(subscriber);
        }
        subscriber.setSoftBounceStreak(streak);
        subscriber.setLastSoftBounceDate(day);
        return Handled.of(WebhookResult.SOFT_BOUNCE_COUNTED);
    }

    private Handled resetStreak(Event event) {
        Optional<SentTo> sent = sentDay(event);
        if (sent.isEmpty()) {
            return Handled.of(WebhookResult.RECORDED);
        }
        Optional<Subscriber> found = lock(sent.get().subscriberId());
        if (found.isEmpty()) {
            return Handled.of(WebhookResult.RECORDED);
        }
        Subscriber subscriber = found.get();
        LocalDate last = subscriber.getLastSoftBounceDate();
        if (last != null && sent.get().day().isBefore(last)) {
            return Handled.of(WebhookResult.RECORDED);
        }
        subscriber.setSoftBounceStreak(0);
        return Handled.of(WebhookResult.STREAK_RESET);
    }

    private Handled delete(Subscriber subscriber) {
        log.info("반송으로 구독자 삭제: subscriberId={}", subscriber.getId());
        entityManager.remove(subscriber);
        return new Handled(
                WebhookResult.DELETED, subscriber.getStatus() == SubscriberStatus.ACTIVE ? clock.instant() : null);
    }

    private record Handled(WebhookResult result, @Nullable Instant activeDeletedAt) {

        static Handled of(WebhookResult result) {
            return new Handled(result, null);
        }
    }

    private Optional<Delivery> findDelivery(Event event) {
        return event.messageId().flatMap(deliveries::findByMessageId);
    }

    private Optional<SentTo> sentTo(Delivery delivery) {
        SentTo sent = delivery.getSubscriber() == null
                ? null
                : new SentTo(delivery.getSubscriber().getId(), delivery.getRun().getRunDate());
        return Optional.ofNullable(sent);
    }

    private Optional<SentTo> sentDay(Event event) {
        return findDelivery(event).flatMap(this::sentTo);
    }

    private Optional<Subscriber> lock(@Nullable Long subscriberId) {
        return Optional.ofNullable(entityManager.find(Subscriber.class, subscriberId, LockModeType.PESSIMISTIC_WRITE));
    }

    private record SentTo(@Nullable Long subscriberId, LocalDate day) {}

    enum Kind {
        HARD,
        SOFT,
        DELIVERED,
        OTHER
    }

    record Event(
            String type, Kind kind, Optional<String> messageId, Optional<String> to, Optional<Instant> createdAt) {}

    static Event parse(String body) {
        JsonNode root;
        try {
            root = JSON.readTree(body);
        } catch (JacksonException e) {
            throw new InvalidWebhookPayloadException("웹훅 본문이 JSON이 아닙니다.", null);
        }
        if (root == null
                || !root.isObject()
                || !root.path("type").isString()
                || root.path("type").asString().isBlank()) {
            throw new InvalidWebhookPayloadException("웹훅 본문에 type이 없습니다.", null);
        }
        String type = root.path("type").asString();
        if (type.length() > MAX_TYPE_LENGTH) {
            type = type.substring(0, MAX_TYPE_LENGTH);
        }
        JsonNode data = root.path("data");
        Kind kind = switch (type) {
            case COMPLAINED -> Kind.HARD;
            case DELIVERED -> Kind.DELIVERED;
            case BOUNCED ->
                switch (data.path("bounce").path("type").asString("")) {
                    case PERMANENT -> Kind.HARD;
                    case TRANSIENT -> Kind.SOFT;
                    default -> Kind.OTHER;
                };
            default -> Kind.OTHER;
        };
        Optional<Instant> createdAt = instant(data.path("created_at")).or(() -> instant(root.path("created_at")));
        return new Event(type, kind, text(data.path("email_id")), firstRecipient(data.path("to")), createdAt);
    }

    static Optional<Instant> instant(JsonNode node) {
        return text(node).flatMap(value -> {
            try {
                return Optional.of(OffsetDateTime.parse(value.strip().replace(' ', 'T'), RESEND_TIME)
                        .toInstant());
            } catch (DateTimeParseException e) {
                return Optional.empty();
            }
        });
    }

    private static Optional<String> firstRecipient(JsonNode to) {
        JsonNode first = to.isArray() ? to.path(0) : to;
        return text(first).map(email -> email.strip().toLowerCase(Locale.ROOT));
    }

    private static Optional<String> text(JsonNode node) {
        return node.isString() && !node.asString().isBlank() ? Optional.of(node.asString()) : Optional.empty();
    }
}
