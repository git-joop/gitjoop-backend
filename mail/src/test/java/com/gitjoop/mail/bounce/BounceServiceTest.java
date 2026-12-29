package com.gitjoop.mail.bounce;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.gitjoop.core.delivery.DeliveryRepository;
import com.gitjoop.core.delivery.DeliveryStatus;
import com.gitjoop.core.run.DailyRun;
import com.gitjoop.core.run.DailyRunRepository;
import com.gitjoop.core.run.DailyRunStatus;
import com.gitjoop.core.subscription.Subscriber;
import com.gitjoop.core.subscription.SubscriberRepository;
import com.gitjoop.core.subscription.SubscriberStatus;
import com.gitjoop.core.testsupport.DatabaseCleaner;
import com.gitjoop.core.testsupport.DeliveryBuilder;
import com.gitjoop.core.testsupport.PostgresContainerConfiguration;
import com.gitjoop.core.testsupport.TestGitjoopProperties;
import jakarta.persistence.EntityManager;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * BE-009 반송 처리 수용 기준을 실제 DB(postgres:18, Flyway)로 확인한다. 웹훅마다 커밋하므로 테스트 트랜잭션을 쓰지 않는다.
 */
@SpringBootTest(
        classes = BounceTestApplication.class,
        properties = {
            TestGitjoopProperties.PUBLIC_BASE_URL,
            TestGitjoopProperties.OPERATOR_ADDRESS,
            TestGitjoopProperties.FROM_ADDRESS,
            TestGitjoopProperties.RESEND_WEBHOOK_SECRET,
            "spring.jpa.hibernate.ddl-auto=validate"
        })
@Import(PostgresContainerConfiguration.class)
@ExtendWith(OutputCaptureExtension.class)
class BounceServiceTest {

    static final LocalDate DAY1 = LocalDate.of(2026, 11, 24);
    static final Instant NOW = BounceTestApplication.NOW;

    @Autowired
    BounceService service;

    @Autowired
    SubscriberRepository subscribers;

    @Autowired
    DeliveryRepository deliveries;

    @Autowired
    DailyRunRepository runs;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    EntityManager em;

    @Autowired
    TransactionTemplate tx;

    private final AtomicInteger seq = new AtomicInteger();

    @BeforeEach
    void clean() {
        new DatabaseCleaner(jdbc).clean();
    }

    // ── 영구 반송·스팸 신고: 바로 삭제 ──────────────────────────────────────

    @Test
    void 영구_반송이면_그_구독자가_바로_삭제되고_발송_행도_지워진다() {
        Subscriber a = active("a@example.com");
        Subscriber b = active("b@example.com");
        String messageId = sent(a, DAY1);
        sent(b, DAY1);

        WebhookResult result = service.handle(nextId(), bounced(messageId, "a@example.com", "Permanent"));

        assertThat(result).isEqualTo(WebhookResult.DELETED);
        assertThat(subscribers.findById(a.getId())).isEmpty();
        assertThat(subscribers.findById(b.getId())).isPresent();
        assertThat(deliveries.findAll())
                .extracting(d -> d.getSubscriber().getId())
                .containsExactly(b.getId());
    }

    @Test
    void 스팸_신고면_그_구독자가_바로_삭제된다() {
        Subscriber a = active("a@example.com");
        String messageId = sent(a, DAY1);

        assertThat(service.handle(nextId(), complained(messageId, "a@example.com")))
                .isEqualTo(WebhookResult.DELETED);
        assertThat(subscribers.findById(a.getId())).isEmpty();
    }

    @Test
    void 발송_행이_없는_메일의_영구_반송은_주소로_찾아_삭제한다() {
        Subscriber pending = subscribers.save(new Subscriber("new@example.com", "tok-new", NOW));

        // 인증 메일처럼 delivery에 없는 메시지 ID. 대소문자가 달라도 같은 주소
        assertThat(service.handle(nextId(), bounced("verify-mail-id", " New@Example.com", "Permanent")))
                .isEqualTo(WebhookResult.DELETED);
        assertThat(subscribers.findById(pending.getId())).isEmpty();
    }

    // ── 다시 구독한 사람 (BE-024) ──────────────────────────────────────────

    @Test
    void 발송_행이_없는_영구_반송이_구독자보다_먼저_생긴_이벤트면_구독자가_남고_기록만_한다() {
        Subscriber again = subscriberCreatedAt("again@example.com", Instant.parse("2026-11-30T09:00:00Z"));

        WebhookResult result = service.handle(
                "msg_old_bounce", bouncedAt("verify-mail-id", "again@example.com", "2026-11-30T08:59:59.999Z", null));

        assertThat(result).isEqualTo(WebhookResult.RECORDED);
        assertThat(subscribers.findById(again.getId())).isPresent();
        assertThat(jdbc.queryForList("select event_id from processed_webhook_event", String.class))
                .containsExactly("msg_old_bounce");
    }

    @Test
    void 발송_행이_없는_영구_반송이_구독자보다_나중에_생긴_이벤트면_지금처럼_삭제한다() {
        Subscriber again = subscriberCreatedAt("again@example.com", Instant.parse("2026-11-30T09:00:00Z"));

        assertThat(service.handle(
                        nextId(), bouncedAt("verify-mail-id", "again@example.com", "2026-11-30T09:00:00.001Z", null)))
                .isEqualTo(WebhookResult.DELETED);
        assertThat(subscribers.findById(again.getId())).isEmpty();
    }

    @Test
    void 스팸_신고도_구독자보다_먼저_생긴_이벤트면_지우지_않는다() {
        Subscriber again = subscriberCreatedAt("again@example.com", Instant.parse("2026-11-30T09:00:00Z"));
        String body = "{\"type\":\"email.complained\",\"created_at\":\"2026-11-30T08:00:00.000Z\",\"data\":{"
                + "\"created_at\":\"2026-11-30T08:00:00.000Z\",\"email_id\":\"verify-mail-id\","
                + "\"to\":[\"again@example.com\"]}}";

        assertThat(service.handle(nextId(), body)).isEqualTo(WebhookResult.RECORDED);
        assertThat(subscribers.findById(again.getId())).isPresent();
    }

    @Test
    void data_created_at이_없으면_최상위_created_at으로_비교한다() {
        Subscriber again = subscriberCreatedAt("again@example.com", Instant.parse("2026-11-30T09:00:00Z"));

        assertThat(service.handle(
                        nextId(), bouncedAt("verify-mail-id", "again@example.com", null, "2026-11-30T08:00:00.000Z")))
                .isEqualTo(WebhookResult.RECORDED);
        assertThat(service.handle(
                        nextId(), bouncedAt("verify-mail-id", "again@example.com", null, "2026-11-30T10:00:00.000Z")))
                .isEqualTo(WebhookResult.DELETED);
        assertThat(subscribers.findById(again.getId())).isEmpty();
    }

    @Test
    void 이벤트_시각이_없거나_읽을_수_없으면_지금처럼_삭제한다() {
        Subscriber a = subscriberCreatedAt("a@example.com", Instant.parse("2026-11-30T09:00:00Z"));
        Subscriber b = subscriberCreatedAt("b@example.com", Instant.parse("2026-11-30T09:00:00Z"));

        assertThat(service.handle(nextId(), bouncedAt("verify-a", "a@example.com", null, null)))
                .isEqualTo(WebhookResult.DELETED);
        assertThat(service.handle(nextId(), bouncedAt("verify-b", "b@example.com", "어제", "not-a-time")))
                .isEqualTo(WebhookResult.DELETED);
        assertThat(subscribers.findById(a.getId())).isEmpty();
        assertThat(subscribers.findById(b.getId())).isEmpty();
    }

    @Test
    void 발송_행이_있는_영구_반송은_이벤트_시각과_상관없이_그_구독자를_지운다() {
        Subscriber a = active("a@example.com");
        String messageId = sent(a, DAY1);

        // 발송 행이 있으면 그 행의 구독자가 곧 받은 사람이므로 시각을 비교하지 않는다
        assertThat(service.handle(nextId(), bouncedAt(messageId, "a@example.com", "2020-01-01T00:00:00Z", null)))
                .isEqualTo(WebhookResult.DELETED);
        assertThat(subscribers.findById(a.getId())).isEmpty();
    }

    @Test
    void 모르는_주소의_영구_반송은_기록만_한다() {
        Subscriber a = active("a@example.com");

        assertThat(service.handle(nextId(), bounced("unknown", "x@example.com", "Permanent")))
                .isEqualTo(WebhookResult.RECORDED);
        assertThat(subscribers.findById(a.getId())).isPresent();
        assertThat(processedCount()).isEqualTo(1);
    }

    @Test
    void 미리보기_운영자_발송의_이벤트는_분류와_상관없이_기록만_한다() {
        // 운영자 주소가 구독자이기도 해도, 발송 행이 있으면(운영자 행) 주소로 찾지 않는다(01-backend-setup.md §5.2)
        String operatorEmail = "operator@gitjoop.test";
        Subscriber a = active(operatorEmail);
        DailyRun run = runs.save(new DailyRun(DAY1, DailyRunStatus.SENT, NOW));
        tx.executeWithoutResult(s -> DeliveryBuilder.forOperator(run, NOW)
                .messageId("preview-msg")
                .status(DeliveryStatus.SENT)
                .save(em));

        assertThat(service.handle(nextId(), bounced("preview-msg", operatorEmail, "Permanent")))
                .isEqualTo(WebhookResult.RECORDED);
        assertThat(service.handle(nextId(), complained("preview-msg", operatorEmail)))
                .isEqualTo(WebhookResult.RECORDED);
        assertThat(service.handle(nextId(), bounced("preview-msg", operatorEmail, "Transient")))
                .isEqualTo(WebhookResult.RECORDED);
        assertThat(service.handle(nextId(), delivered("preview-msg"))).isEqualTo(WebhookResult.RECORDED);

        Subscriber after = subscribers.findById(a.getId()).orElseThrow();
        assertThat(after.getSoftBounceStreak()).isZero();
        assertThat(after.getLastSoftBounceDate()).isNull();
        assertThat(deliveries.count()).isEqualTo(1);
        assertThat(processedCount()).isEqualTo(4);
    }

    // ── 일시 반송: 서로 다른 날 3번이면 삭제, 전달됨이면 0 ─────────────────────────

    @Test
    void 서로_다른_날의_일시_반송_3번이면_삭제된다() {
        Subscriber a = active("a@example.com");

        assertThat(service.handle(nextId(), transientBounce(sent(a, DAY1))))
                .isEqualTo(WebhookResult.SOFT_BOUNCE_COUNTED);
        assertThat(streak(a)).isEqualTo(1);
        assertThat(service.handle(nextId(), transientBounce(sent(a, DAY1.plusDays(1)))))
                .isEqualTo(WebhookResult.SOFT_BOUNCE_COUNTED);
        assertThat(streak(a)).isEqualTo(2);
        // 발송하지 않은 날(DAY1+2)은 연속을 끊지 않는다: 깃줍이 보낸 날 기준
        assertThat(service.handle(nextId(), transientBounce(sent(a, DAY1.plusDays(3)))))
                .isEqualTo(WebhookResult.DELETED);

        assertThat(subscribers.findById(a.getId())).isEmpty();
    }

    @Test
    void 그_사이_전달됨이_오면_연속_횟수가_0이_된다() {
        Subscriber a = active("a@example.com");
        service.handle(nextId(), transientBounce(sent(a, DAY1)));
        service.handle(nextId(), transientBounce(sent(a, DAY1.plusDays(1))));
        assertThat(streak(a)).isEqualTo(2);

        assertThat(service.handle(nextId(), delivered(sent(a, DAY1.plusDays(2)))))
                .isEqualTo(WebhookResult.STREAK_RESET);
        assertThat(streak(a)).isZero();

        // 다시 1부터 센다: 3번째 일시 반송이 와도 연속은 1이라 삭제되지 않는다
        service.handle(nextId(), transientBounce(sent(a, DAY1.plusDays(3))));
        assertThat(streak(a)).isEqualTo(1);
        service.handle(nextId(), transientBounce(sent(a, DAY1.plusDays(4))));
        assertThat(streak(a)).isEqualTo(2);
        assertThat(subscribers.findById(a.getId())).isPresent();
    }

    @Test
    void 같은_날의_일시_반송은_이벤트가_달라도_한_번만_센다() {
        Subscriber a = active("a@example.com");
        String messageId = sent(a, DAY1);

        service.handle(nextId(), transientBounce(messageId));
        assertThat(service.handle(nextId(), transientBounce(messageId))).isEqualTo(WebhookResult.RECORDED);
        service.handle(nextId(), transientBounce(sent(a, DAY1.plusDays(1))));

        assertThat(streak(a)).isEqualTo(2);
    }

    @Test
    void 늦게_도착한_지난_날의_이벤트는_연속을_바꾸지_않는다() {
        Subscriber a = active("a@example.com");
        String day1 = sent(a, DAY1);
        String day2 = sent(a, DAY1.plusDays(1));
        service.handle(nextId(), transientBounce(day2));

        assertThat(service.handle(nextId(), transientBounce(day1))).isEqualTo(WebhookResult.RECORDED);
        assertThat(service.handle(nextId(), delivered(day1))).isEqualTo(WebhookResult.RECORDED);
        assertThat(streak(a)).isEqualTo(1);
    }

    @Test
    void 발송_행이_없는_일시_반송과_전달됨은_기록만_한다() {
        Subscriber a = active("a@example.com");

        assertThat(service.handle(nextId(), transientBounce("verify-mail-id"))).isEqualTo(WebhookResult.RECORDED);
        assertThat(service.handle(nextId(), delivered("verify-mail-id"))).isEqualTo(WebhookResult.RECORDED);
        assertThat(streak(a)).isZero();
    }

    // ── 같은 이벤트 ID ───────────────────────────────────────────────────

    @Test
    void 같은_이벤트_ID가_두_번_와도_횟수는_1번만_늘어난다() {
        Subscriber a = active("a@example.com");
        String body = transientBounce(sent(a, DAY1));

        assertThat(service.handle("msg_same", body)).isEqualTo(WebhookResult.SOFT_BOUNCE_COUNTED);
        assertThat(service.handle("msg_same", body)).isEqualTo(WebhookResult.DUPLICATE);

        assertThat(streak(a)).isEqualTo(1);
        assertThat(processedCount()).isEqualTo(1);
    }

    @Test
    void 같은_이벤트_ID가_다른_날의_내용으로_와도_다시_처리하지_않는다() {
        Subscriber a = active("a@example.com");
        service.handle("msg_same", transientBounce(sent(a, DAY1)));

        assertThat(service.handle("msg_same", transientBounce(sent(a, DAY1.plusDays(1)))))
                .isEqualTo(WebhookResult.DUPLICATE);
        assertThat(streak(a)).isEqualTo(1);
    }

    @Test
    void 같은_이벤트_ID가_동시에_와도_횟수는_1번만_늘어난다() throws Exception {
        Subscriber a = active("a@example.com");
        String body = transientBounce(sent(a, DAY1));
        int threads = 4;
        CountDownLatch start = new CountDownLatch(1);
        List<Future<WebhookResult>> results = new ArrayList<>();
        try (ExecutorService pool = Executors.newFixedThreadPool(threads)) {
            for (int i = 0; i < threads; i++) {
                Callable<WebhookResult> call = () -> {
                    start.await();
                    return service.handle("msg_race", body);
                };
                results.add(pool.submit(call));
            }
            start.countDown();
            List<WebhookResult> outcomes = new ArrayList<>();
            for (Future<WebhookResult> f : results) {
                outcomes.add(f.get());
            }
            assertThat(outcomes).containsOnlyOnce(WebhookResult.SOFT_BOUNCE_COUNTED);
            assertThat(outcomes).filteredOn(r -> r == WebhookResult.DUPLICATE).hasSize(threads - 1);
        }
        assertThat(streak(a)).isEqualTo(1);
    }

    // ── 그 외 ──────────────────────────────────────────────────────────

    @Test
    void 그_외_이벤트는_기록만_하고_원문과_주소는_저장하지_않는다() {
        Subscriber a = active("a@example.com");
        String messageId = sent(a, DAY1);

        assertThat(service.handle("msg_sent", event("email.sent", messageId, "a@example.com", null)))
                .isEqualTo(WebhookResult.RECORDED);
        assertThat(service.handle("msg_undetermined", bounced(messageId, "a@example.com", "Undetermined")))
                .isEqualTo(WebhookResult.RECORDED);

        assertThat(streak(a)).isZero();
        assertThat(jdbc.queryForList(
                        "select event_id || '|' || event_type from processed_webhook_event order by 1", String.class))
                .containsExactly("msg_sent|email.sent", "msg_undetermined|email.bounced");
        assertThat(jdbc.queryForObject(
                        "select count(*) from information_schema.columns"
                                + " where table_name = 'processed_webhook_event'",
                        Integer.class))
                .isEqualTo(3);
    }

    @Test
    void 본문을_읽을_수_없으면_아무것도_바꾸지_않는다() {
        assertThatThrownBy(() -> service.handle("msg_bad", "not json"))
                .isInstanceOf(InvalidWebhookPayloadException.class);
        assertThatThrownBy(() -> service.handle("msg_bad", "{\"data\":{}}"))
                .isInstanceOf(InvalidWebhookPayloadException.class);
        assertThat(processedCount()).isZero();
    }

    // ── 준비 ───────────────────────────────────────────────────────────

    @Test
    void 반송_처리_로그에는_구독자_ID만_쓰고_주소는_쓰지_않는다(CapturedOutput output) {
        Subscriber a = active("logged-a@example.com");
        Subscriber b = active("logged-b@example.com");
        String messageId = sent(a, DAY1);

        service.handle(nextId(), bounced(messageId, "logged-a@example.com", "Permanent"));
        service.handle(nextId(), bounced("verify-mail-id", "logged-b@example.com", "Permanent"));

        assertThat(output.getAll())
                .contains("subscriberId=" + a.getId())
                .contains("subscriberId=" + b.getId())
                .doesNotContain("logged-a@example.com")
                .doesNotContain("logged-b@example.com");
    }

    @Test
    void 이벤트_ID는_200자까지_저장한다() {
        String id = "m".repeat(200);

        assertThat(service.handle(id, event("email.sent", "none", "a@example.com", null)))
                .isEqualTo(WebhookResult.RECORDED);
        assertThat(jdbc.queryForList("select event_id from processed_webhook_event", String.class))
                .containsExactly(id);
    }

    // ── BE-149: 하루 운영 숫자 (F-061) ───────────────────────────────────────

    /** 활성 구독자 수, 새 구독, 해지. */
    private void assertOpsStat(int active, int joined, int left) {
        assertThat(jdbc.queryForList(
                        "select stat_date || ' ' || active_subscribers || ' ' || new_subscribers || ' ' || left_subscribers"
                                + " from daily_ops_stat",
                        String.class))
                .containsExactly("2026-11-30 " + active + " " + joined + " " + left);
    }

    @Test
    void 활성_구독자가_영구_반송_스팸_신고_일시_반송_3일로_지워지면_해지가_1씩_는다() {
        Subscriber hard = active("hard@example.com");
        Subscriber spam = active("spam@example.com");
        Subscriber soft = active("soft@example.com");
        active("stay@example.com");

        String hardBody = bounced(sent(hard, DAY1), "hard@example.com", "Permanent");
        service.handle("msg_hard", hardBody);
        assertOpsStat(3, 0, 1);
        assertThat(service.handle("msg_hard", hardBody)).isEqualTo(WebhookResult.DUPLICATE);
        assertThat(service.handle(nextId(), hardBody)).isEqualTo(WebhookResult.RECORDED);
        assertOpsStat(3, 0, 1);

        service.handle(nextId(), complained(sent(spam, DAY1), "spam@example.com"));
        assertOpsStat(2, 0, 2);

        service.handle(nextId(), transientBounce(sent(soft, DAY1)));
        service.handle(nextId(), transientBounce(sent(soft, DAY1.plusDays(1))));
        assertOpsStat(2, 0, 2);
        assertThat(service.handle(nextId(), transientBounce(sent(soft, DAY1.plusDays(2)))))
                .isEqualTo(WebhookResult.DELETED);
        assertOpsStat(1, 0, 3);
    }

    @Test
    void 인증_대기_행이_영구_반송으로_지워지면_해지를_세지_않는다() {
        subscribers.save(new Subscriber("new@example.com", "tok-new", NOW));

        assertThat(service.handle(nextId(), bounced("verify-mail-id", "new@example.com", "Permanent")))
                .isEqualTo(WebhookResult.DELETED);

        assertThat(jdbc.queryForObject("select count(*) from daily_ops_stat", Integer.class))
                .isZero();
    }

    @Test
    void 숫자를_쓰지_못해도_웹훅_결과와_삭제는_같고_로그에_주소가_없다(CapturedOutput output) {
        Subscriber a = active("ops-fail@example.com");
        String messageId = sent(a, DAY1);
        jdbc.execute("alter table daily_ops_stat add constraint test_ops_stat_fails check (stat_date is null)");
        try {
            assertThat(service.handle(nextId(), complained(messageId, "ops-fail@example.com")))
                    .isEqualTo(WebhookResult.DELETED);
        } finally {
            jdbc.execute("alter table daily_ops_stat drop constraint test_ops_stat_fails");
        }

        assertThat(subscribers.findById(a.getId())).isEmpty();
        assertThat(jdbc.queryForObject("select count(*) from processed_webhook_event", Integer.class))
                .isEqualTo(1);
        assertThat(output.getAll())
                .contains("하루 운영 숫자를 적지 못함(해지): DataIntegrityViolationException")
                .doesNotContain("ops-fail@example.com");
    }

    private Subscriber active(String email) {
        Subscriber s = new Subscriber(email, "tok-" + email, NOW);
        s.setStatus(SubscriberStatus.ACTIVE);
        s.setActivatedAt(NOW);
        return subscribers.save(s);
    }

    /** 이 시각에 행이 생긴(다시 구독한) 활성 구독자. */
    private Subscriber subscriberCreatedAt(String email, Instant createdAt) {
        Subscriber s = new Subscriber(email, "tok-" + email, createdAt);
        s.setStatus(SubscriberStatus.ACTIVE);
        s.setActivatedAt(createdAt);
        return subscribers.save(s);
    }

    /** 그날 그 구독자에게 보낸 발송 행을 만들고 메시지 ID를 돌려준다. */
    private String sent(Subscriber subscriber, LocalDate day) {
        DailyRun run = runs.findAll().stream()
                .filter(r -> r.getRunDate().equals(day))
                .findFirst()
                .orElseGet(() -> runs.save(new DailyRun(day, DailyRunStatus.SENT, NOW)));
        String messageId = "re-" + day + "-" + subscriber.getId() + "-" + seq.incrementAndGet();
        tx.executeWithoutResult(s -> DeliveryBuilder.forSubscriber(run, subscriber, NOW)
                .messageId(messageId)
                .status(DeliveryStatus.SENT)
                .save(em));
        return messageId;
    }

    private int streak(Subscriber s) {
        return subscribers.findById(s.getId()).orElseThrow().getSoftBounceStreak();
    }

    private int processedCount() {
        return jdbc.queryForObject("select count(*) from processed_webhook_event", Integer.class);
    }

    private String nextId() {
        return "msg_" + seq.incrementAndGet();
    }

    static String bounced(String messageId, String to, String bounceType) {
        return event("email.bounced", messageId, to, bounceType);
    }

    static String transientBounce(String messageId) {
        return bounced(messageId, "someone@example.com", "Transient");
    }

    static String complained(String messageId, String to) {
        return event("email.complained", messageId, to, null);
    }

    static String delivered(String messageId) {
        return event("email.delivered", messageId, "someone@example.com", null);
    }

    /** 영구 반송 본문. 시각이 {@code null}이면 그 칸을 넣지 않는다. */
    static String bouncedAt(String messageId, String to, String dataCreatedAt, String topCreatedAt) {
        String top = topCreatedAt == null ? "" : ",\"created_at\":\"" + topCreatedAt + "\"";
        String data = dataCreatedAt == null ? "" : "\"created_at\":\"" + dataCreatedAt + "\",";
        return "{\"type\":\"email.bounced\"" + top + ",\"data\":{" + data
                + "\"email_id\":\"" + messageId + "\",\"to\":[\"" + to + "\"],"
                + "\"bounce\":{\"message\":\"x\",\"subType\":\"General\",\"type\":\"Permanent\"}}}";
    }

    /** Resend 웹훅 본문 모양 (https://resend.com/docs/dashboard/webhooks/event-types). */
    static String event(String type, String messageId, String to, String bounceType) {
        String bounce = bounceType == null
                ? ""
                : ",\"bounce\":{\"message\":\"x\",\"subType\":\"General\",\"type\":\"" + bounceType + "\"}";
        String recipients = to == null ? "[]" : "[\"" + to + "\"]";
        return "{\"type\":\"" + type + "\",\"created_at\":\"2026-11-30T00:00:00.000Z\",\"data\":{"
                + "\"created_at\":\"2026-11-30T00:00:00.000Z\",\"email_id\":\"" + messageId + "\","
                + "\"from\":\"hello@gitjoop.test\",\"to\":" + recipients + ",\"subject\":\"s\"" + bounce + "}}";
    }
}
