package com.gitjoop.mail.bounce;

import com.gitjoop.core.config.GitjoopProperties;
import com.gitjoop.core.delivery.Delivery;
import com.gitjoop.core.delivery.DeliveryRepository;
import com.gitjoop.core.subscription.Subscriber;
import com.gitjoop.core.subscription.SubscriberRepository;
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
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Resend 반송 웹훅 처리 (F-028, DEC-15, 01-backend-setup.md §5.2). 서명 검증은 부르는 쪽(웹훅 컨트롤러)이 먼저 한다.
 *
 * <table>
 *   <tr><th>이벤트</th><th>처리</th></tr>
 *   <tr><td>{@code email.bounced}, {@code bounce.type = Permanent}</td><td>구독자 바로 삭제</td></tr>
 *   <tr><td>{@code email.complained}</td><td>구독자 바로 삭제</td></tr>
 *   <tr><td>{@code email.bounced}, {@code bounce.type = Transient}</td>
 *       <td>연속 횟수 +1, 기준({@code gitjoop.bounce.soft-bounce-delete-threshold}, 3) 이상이면 삭제</td></tr>
 *   <tr><td>{@code email.delivered}</td><td>연속 횟수 0</td></tr>
 *   <tr><td>그 외 ({@code Undetermined} 반송, {@code email.delivery_delayed} 등)</td><td>기록만</td></tr>
 * </table>
 *
 * <ul>
 *   <li><b>같은 이벤트 한 번만</b>: 이벤트 ID({@code svix-id})를 {@code processed_webhook_event}에 처리와 같은 트랜잭션으로
 *       저장한다. 이미 있으면 아무것도 하지 않는다. 동시에 같은 ID가 오면 기본 키 충돌로 한쪽이 되돌려지고 중복으로 본다.</li>
 *   <li><b>구독자 찾기</b>: {@code data.email_id}(Resend 메시지 ID)로 발송 행({@code delivery})을 찾아 그 구독자로 본다.
 *       영구 반송·스팸 신고는 발송 행이 없으면(인증 메일 등) {@code data.to}의 주소(소문자)로도 찾는다.
 *       미리보기(운영자) 발송 행의 이벤트는 분류와 상관없이 기록만 한다(주소로 찾지 않음).
 *       주소로 찾은 구독자 행이 이벤트 시각({@code data.created_at}, 없으면 최상위 {@code created_at})보다 나중에 생겼으면
 *       예전 구독자에게 간 메일이므로 지우지 않고 기록만 한다(시각이 없거나 읽을 수 없으면 지운다).</li>
 *   <li><b>"3일 연속"의 날</b>: 깃줍이 메일을 보낸 날, 즉 발송 행의 실행 날짜로 센다. 같은 날의 일시 반송은 한 번만 세고,
 *       발송 행이 없는 일시 반송·전달됨은 기록만 한다. 발송하지 않은 날은 연속을 끊지도 늘리지도 않는다.</li>
 *   <li><b>순서가 뒤바뀐 이벤트</b>: 마지막으로 센 일시 반송 날 이전 날의 일시 반송은 세지 않고, 그보다 이전 날의 전달됨은
 *       연속을 되돌리지 않는다.</li>
 *   <li>웹훅 원문·이메일 주소는 저장하지 않고, 로그에는 구독자 ID만 쓴다 (02-architecture.md §4.3).</li>
 * </ul>
 */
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
    private final TransactionTemplate tx;
    private final Clock clock;
    private final int softBounceThreshold;

    public BounceService(
            ProcessedWebhookEventRepository processed,
            DeliveryRepository deliveries,
            SubscriberRepository subscribers,
            EntityManager entityManager,
            PlatformTransactionManager transactionManager,
            Clock clock,
            GitjoopProperties properties) {
        this.processed = processed;
        this.deliveries = deliveries;
        this.subscribers = subscribers;
        this.entityManager = entityManager;
        this.tx = new TransactionTemplate(transactionManager);
        this.clock = clock;
        this.softBounceThreshold = properties.bounce().softBounceDeleteThreshold();
    }

    /**
     * 서명을 검증한 웹훅 한 건을 처리한다.
     *
     * @param eventId 이벤트 ID ({@code svix-id})
     * @param body    요청 본문 원문
     * @throws InvalidWebhookPayloadException 본문이 JSON 객체가 아니거나 {@code type}이 없을 때 (아무것도 바꾸지 않음)
     */
    public WebhookResult handle(String eventId, String body) {
        Event event = parse(body);
        try {
            return tx.execute(status -> process(eventId, event));
        } catch (RuntimeException e) {
            // 같은 이벤트 ID가 동시에 와서 다른 요청이 먼저 저장했으면 기본 키 충돌이 난다(번역 여부와 상관없이).
            // 그 경우만 중복으로 보고, 다른 실패는 그대로 던져 Resend가 다시 보내게 한다.
            // 판정 조회마저 실패하면(DB 연결 끊김 등) 원래 예외를 던지고 조회 예외는 suppressed로 붙인다 (BE-024).
            boolean duplicate;
            try {
                duplicate = processed.existsById(eventId);
            } catch (RuntimeException lookupFailure) {
                e.addSuppressed(lookupFailure);
                throw e;
            }
            if (duplicate) {
                log.info("반송 웹훅 이벤트 중복(동시 요청): {}", eventId);
                return WebhookResult.DUPLICATE;
            }
            throw e;
        }
    }

    private WebhookResult process(String eventId, Event event) {
        if (processed.existsById(eventId)) {
            log.info("반송 웹훅 이벤트 중복: {} ({})", eventId, event.type());
            return WebhookResult.DUPLICATE;
        }
        entityManager.persist(new ProcessedWebhookEvent(eventId, event.type(), clock.instant()));
        entityManager.flush(); // 동시 요청이면 여기서 기본 키 충돌

        WebhookResult result = switch (event.kind()) {
            case HARD -> deleteNow(event);
            case SOFT -> countSoftBounce(event);
            case DELIVERED -> resetStreak(event);
            case OTHER -> WebhookResult.RECORDED;
        };
        log.info("반송 웹훅 처리: {} {} → {}", eventId, event.type(), result);
        return result;
    }

    // ── 분류별 처리 ──────────────────────────────────────────────────

    private WebhookResult deleteNow(Event event) {
        Optional<Delivery> row = findDelivery(event);
        if (row.isPresent()) {
            // 미리보기(운영자) 발송 행이면 운영자 주소가 구독자이기도 해도 지우지 않고 기록만 한다.
            return row.flatMap(this::sentTo)
                    .map(SentTo::subscriberId)
                    .flatMap(this::lock)
                    .map(this::delete)
                    .orElse(WebhookResult.RECORDED);
        }
        // 주소로 찾는 것은 발송 행이 없을 때(인증 메일 등)뿐이다.
        Optional<Subscriber> found = event.to()
                .flatMap(subscribers::findByEmail)
                .map(Subscriber::getId)
                .flatMap(this::lock);
        if (found.isEmpty()) {
            return WebhookResult.RECORDED;
        }
        Subscriber subscriber = found.get();
        if (event.createdAt()
                .filter(at -> at.isBefore(subscriber.getCreatedAt()))
                .isPresent()) {
            // 메일이 이 구독자 행이 생기기 전에 나갔다: 예전(삭제 전) 구독자에게 간 것이므로 다시 구독한 사람을 지우지 않는다
            // (BE-024, 01-backend-setup.md §5.2).
            log.info("다시 구독하기 전의 영구 반송이라 삭제하지 않음: subscriberId={}", subscriber.getId());
            return WebhookResult.RECORDED;
        }
        return delete(subscriber);
    }

    private WebhookResult countSoftBounce(Event event) {
        Optional<SentTo> sent = sentDay(event);
        if (sent.isEmpty()) {
            return WebhookResult.RECORDED;
        }
        Optional<Subscriber> found = lock(sent.get().subscriberId());
        if (found.isEmpty()) {
            return WebhookResult.RECORDED;
        }
        Subscriber subscriber = found.get();
        LocalDate day = sent.get().day();
        LocalDate last = subscriber.getLastSoftBounceDate();
        if (last != null && !day.isAfter(last)) {
            return WebhookResult.RECORDED; // 같은 날 두 번째이거나 늦게 도착한 지난 날의 일시 반송
        }
        int streak = subscriber.getSoftBounceStreak() + 1;
        if (streak >= softBounceThreshold) {
            return delete(subscriber);
        }
        subscriber.setSoftBounceStreak(streak);
        subscriber.setLastSoftBounceDate(day);
        return WebhookResult.SOFT_BOUNCE_COUNTED;
    }

    private WebhookResult resetStreak(Event event) {
        Optional<SentTo> sent = sentDay(event);
        if (sent.isEmpty()) {
            return WebhookResult.RECORDED;
        }
        Optional<Subscriber> found = lock(sent.get().subscriberId());
        if (found.isEmpty()) {
            return WebhookResult.RECORDED;
        }
        Subscriber subscriber = found.get();
        LocalDate last = subscriber.getLastSoftBounceDate();
        if (last != null && sent.get().day().isBefore(last)) {
            return WebhookResult.RECORDED; // 마지막 일시 반송보다 이전 날의 전달됨은 연속을 되돌리지 않는다
        }
        subscriber.setSoftBounceStreak(0);
        return WebhookResult.STREAK_RESET;
    }

    private WebhookResult delete(Subscriber subscriber) {
        // 발송 행은 DB의 on delete cascade로 함께 지워진다 (02-architecture.md §4.1)
        log.info("반송으로 구독자 삭제: subscriberId={}", subscriber.getId());
        entityManager.remove(subscriber);
        return WebhookResult.DELETED;
    }

    // ── 조회 ────────────────────────────────────────────────────────

    /** 메시지 ID({@code data.email_id})로 찾은 발송 행. 미리보기(운영자) 발송 행도 포함한다. */
    private Optional<Delivery> findDelivery(Event event) {
        return event.messageId().flatMap(deliveries::findByMessageId);
    }

    /** 발송 행의 (구독자 ID, 실행 날짜). 미리보기(운영자) 발송 행은 구독자가 없어 빈 값. */
    private Optional<SentTo> sentTo(Delivery delivery) {
        SentTo sent = delivery.getSubscriber() == null
                ? null
                : new SentTo(delivery.getSubscriber().getId(), delivery.getRun().getRunDate());
        entityManager.detach(delivery); // 구독자를 지울 때 영속성 컨텍스트에 남은 발송 행이 참조하지 않게
        return Optional.ofNullable(sent);
    }

    /** 일시 반송·전달됨용: 구독자 발송 행일 때만 값이 있다(발송 행이 없거나 운영자 행이면 기록만). */
    private Optional<SentTo> sentDay(Event event) {
        return findDelivery(event).flatMap(this::sentTo);
    }

    private Optional<Subscriber> lock(Long subscriberId) {
        return Optional.ofNullable(entityManager.find(Subscriber.class, subscriberId, LockModeType.PESSIMISTIC_WRITE));
    }

    private record SentTo(Long subscriberId, LocalDate day) {}

    // ── 본문 읽기 ────────────────────────────────────────────────────

    enum Kind {
        HARD,
        SOFT,
        DELIVERED,
        OTHER
    }

    /**
     * @param createdAt 이벤트 시각: {@code data.created_at}, 없거나 읽을 수 없으면 최상위 {@code created_at}. 둘 다 없으면 빈 값.
     */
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

    /**
     * Resend 시각 문자열. ISO-8601({@code 2026-11-30T00:00:00.000Z})과 공백 구분·짧은 오프셋
     * ({@code 2026-11-30 00:00:00.000+00}) 모두 읽는다. 오프셋이 없거나 읽을 수 없으면 빈 값.
     */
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
