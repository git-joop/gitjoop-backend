package com.gitjoop.batch.send;

import static com.gitjoop.batch.send.FakeDailyMailService.OPERATOR;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.gitjoop.core.delivery.Delivery;
import com.gitjoop.core.delivery.DeliveryRepository;
import com.gitjoop.core.delivery.DeliveryStatus;
import com.gitjoop.core.delivery.RecipientKind;
import com.gitjoop.core.run.DailyRun;
import com.gitjoop.core.run.DailyRunRepository;
import com.gitjoop.core.run.DailyRunStatus;
import com.gitjoop.core.subscription.Subscriber;
import com.gitjoop.core.subscription.SubscriberRepository;
import com.gitjoop.core.subscription.SubscriberStatus;
import com.gitjoop.core.testsupport.PostgresContainerConfiguration;
import com.gitjoop.core.testsupport.TestGitjoopProperties;
import com.gitjoop.mail.send.MailSendException;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CancellationException;
import java.util.stream.Collectors;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * BE-013 발송 단계 수용 기준을 실제 DB(postgres:18, Flyway V1)로 확인한다. 행마다 커밋하므로 테스트 트랜잭션을 쓰지 않는다.
 *
 * <p>설정값 {@code gitjoop.mail.preview-mode}는 일부러 {@code false}로 둔다. 미리보기 날({@code daily_run.preview = true})에도
 * 발송 단계가 설정값이 아니라 준비 단계에서 고정한 값을 따르는지 보기 위해서다.
 */
@SpringBootTest(classes = SendTestApplication.class, properties = {
        TestGitjoopProperties.PUBLIC_BASE_URL, TestGitjoopProperties.OPERATOR_ADDRESS,
        TestGitjoopProperties.FROM_ADDRESS, "gitjoop.mail.preview-mode=false",
        "spring.jpa.hibernate.ddl-auto=validate"})
@Import(PostgresContainerConfiguration.class)
class SendStepTest {

    static final LocalDate TODAY = LocalDate.of(2026, 11, 30);
    static final Instant NOW = SendTestApplication.NOW;

    @Autowired SendStep sendStep;
    @Autowired PrepareStep prepareStep;
    @Autowired FakeDailyMailService mail;
    @Autowired DailyRunRepository runs;
    @Autowired SubscriberRepository subscribers;
    @Autowired DeliveryRepository deliveries;
    @Autowired JdbcTemplate jdbc;
    @Autowired TransactionTemplate tx;

    @BeforeEach
    void clean() {
        jdbc.execute("truncate table delivery, introduction, release, repo_detail_snapshot, trending_entry,"
                + " trending_snapshot, repository, subscriber, daily_run restart identity cascade");
        mail.reset();
    }

    // ── 대상: 미리보기면 운영자 1통, 아니면 활성 구독자 전원 ─────────────────────────

    @Test
    void 미리보기_날이면_운영자_주소로만_1통_간다() {
        active("a@example.com");
        active("b@example.com");
        DailyRun run = preparedRun(true);

        SendStep.Result result = sendStep.run(run.getId());

        assertThat(mail.sent()).containsExactly(OPERATOR);
        assertThat(result).isEqualTo(new SendStep.Result(1, 0, 0));
        List<Delivery> rows = deliveriesOf(run);
        assertThat(rows).singleElement().satisfies(d -> {
            assertThat(d.getRecipientKind()).isEqualTo(RecipientKind.OPERATOR);
            assertThat(d.getStatus()).isEqualTo(DeliveryStatus.SENT);
            assertThat(d.getMessageId()).isEqualTo("msg-1");
            assertThat(d.getSendingAt()).isEqualTo(NOW);
            assertThat(d.getSentAt()).isEqualTo(NOW);
        });
    }

    @Test
    void 미리보기가_아니면_활성_구독자_전원에게_1통씩_가고_인증_대기는_받지_않는다() {
        active("a@example.com");
        active("b@example.com");
        active("c@example.com");
        pending("waiting@example.com");
        DailyRun run = preparedRun(false);

        SendStep.Result result = sendStep.run(run.getId());

        assertThat(mail.sent()).containsExactly("a@example.com", "b@example.com", "c@example.com");
        assertThat(result).isEqualTo(new SendStep.Result(3, 0, 0));
        assertThat(statusByEmail(run)).isEqualTo(Map.of(
                "a@example.com", DeliveryStatus.SENT,
                "b@example.com", DeliveryStatus.SENT,
                "c@example.com", DeliveryStatus.SENT));
    }

    @Test
    void 준비_이후_설정을_바꿔도_그날_대상은_바뀌지_않는다() {
        active("a@example.com");
        // 준비 때 미리보기 설정이 켜져 있어 preview = true로 고정됐고, 그 뒤 설정을 끄고(false) 재시작한 상황.
        DailyRun run = preparedRun(true);

        prepareStep.run(run.getId()); // 준비가 다시 불려도 고정 값은 그대로
        assertThat(runs.findById(run.getId()).orElseThrow().getPreview()).isTrue();
        sendStep.run(run.getId());

        assertThat(mail.sent()).containsExactly(OPERATOR);
    }

    @Test
    void 준비_전에_발송을_부르면_오류이고_발송_행을_만들지_않는다() {
        active("a@example.com");
        DailyRun run = runs.save(new DailyRun(TODAY, DailyRunStatus.SENDING, NOW));

        assertThatThrownBy(() -> sendStep.run(run.getId())).isInstanceOf(IllegalStateException.class);
        assertThat(deliveriesOf(run)).isEmpty();
        assertThat(mail.sent()).isEmpty();
    }

    // ── 최대 1번 ───────────────────────────────────────────────────────────

    @Test
    void 같은_날_발송_단계를_다시_실행해도_한_구독자에게_두_번_가지_않는다() {
        active("a@example.com");
        active("b@example.com");
        DailyRun run = preparedRun(false);

        sendStep.run(run.getId());
        SendStep.Result again = sendStep.run(run.getId());

        assertThat(mail.sent()).containsExactly("a@example.com", "b@example.com");
        assertThat(again).isEqualTo(new SendStep.Result(0, 0, 0));
        assertThat(deliveriesOf(run)).hasSize(2);
    }

    @Test
    void 미리보기_날에_다시_실행해도_운영자에게_두_번_가지_않는다() {
        DailyRun run = preparedRun(true);

        sendStep.run(run.getId());
        sendStep.run(run.getId());

        assertThat(mail.sent()).containsExactly(OPERATOR);
        assertThat(deliveriesOf(run)).hasSize(1);
    }

    @Test
    void 보내는_중_실패_행은_다시_보내지_않고_대기_행만_보낸다() {
        Subscriber a = active("a@example.com");
        Subscriber b = active("b@example.com");
        Subscriber c = active("c@example.com");
        DailyRun run = preparedRun(false);
        // 앞선 실행이 a를 "보내는 중"에서 멈췄고(서버 중단), b는 실패했고, c는 아직 대기인 상황
        tx.executeWithoutResult(s -> {
            DailyRun managed = runs.findById(run.getId()).orElseThrow();
            deliveries.save(withStatus(Delivery.forSubscriber(managed, a, NOW), DeliveryStatus.SENDING));
            deliveries.save(withStatus(Delivery.forSubscriber(managed, b, NOW), DeliveryStatus.FAILED));
            deliveries.save(Delivery.forSubscriber(managed, c, NOW));
        });

        SendStep.Result result = sendStep.run(run.getId());

        assertThat(mail.sent()).containsExactly("c@example.com");
        assertThat(result).isEqualTo(new SendStep.Result(1, 0, 0));
        assertThat(statusByEmail(run)).isEqualTo(Map.of(
                "a@example.com", DeliveryStatus.SENDING,
                "b@example.com", DeliveryStatus.FAILED,
                "c@example.com", DeliveryStatus.SENT));
    }

    @Test
    void 메일_서비스를_부르기_전에_보내는_중이_커밋돼_있다() {
        active("a@example.com");
        DailyRun run = preparedRun(false);
        mail.beforeSend(to -> {
            // 다른 연결(트랜잭션 밖)에서 읽어도 이미 SENDING이어야 한다.
            String status = jdbc.queryForObject("select status from delivery", String.class);
            assertThat(status).isEqualTo("SENDING");
        });

        SendStep.Result result = sendStep.run(run.getId());

        assertThat(result.sent()).isEqualTo(1);
    }

    // ── 발송 시작 뒤 인증·발송 중 수신 거부 ──────────────────────────────────────

    @Test
    void 발송_시작_뒤_인증한_구독자는_그날_받지_않는다() {
        active("a@example.com");
        active("b@example.com");
        DailyRun run = preparedRun(false);
        mail.beforeSend(to -> {
            if (to.equals("a@example.com")) {
                active("late@example.com");
            }
        });

        sendStep.run(run.getId());
        sendStep.run(run.getId()); // 다시 실행해도 대상은 처음 고정한 그대로

        assertThat(mail.sent()).containsExactly("a@example.com", "b@example.com");
        assertThat(statusByEmail(run)).doesNotContainKey("late@example.com");
    }

    @Test
    void 발송_중_수신_거부한_구독자는_남은_발송에서_빠진다() {
        active("a@example.com");
        active("b@example.com");
        Subscriber c = active("c@example.com");
        DailyRun run = preparedRun(false);
        mail.beforeSend(to -> {
            if (to.equals("a@example.com")) {
                tx.executeWithoutResult(s -> subscribers.deleteByUnsubscribeToken(c.getUnsubscribeToken()));
            }
        });

        SendStep.Result result = sendStep.run(run.getId());

        assertThat(mail.sent()).containsExactly("a@example.com", "b@example.com");
        assertThat(result).isEqualTo(new SendStep.Result(2, 0, 1));
        assertThat(statusByEmail(run)).containsOnlyKeys("a@example.com", "b@example.com");
    }

    // ── 행마다 모든 예외를 잡음 ─────────────────────────────────────────────────

    @Test
    void 발송_중_인터럽트되면_남은_대기_행을_두고_CancellationException을_던진다() {
        active("a@example.com");
        active("b@example.com");
        active("c@example.com");
        DailyRun run = preparedRun(false);
        mail.beforeSend(to -> {
            if (to.equals("a@example.com")) {
                Thread.currentThread().interrupt(); // a를 보내는 동안 앱 종료
            }
        });

        try {
            assertThatThrownBy(() -> sendStep.run(run.getId())).isInstanceOf(CancellationException.class);
        } finally {
            Thread.interrupted(); // 다음 테스트에 인터럽트 표시를 남기지 않는다
        }

        assertThat(mail.sent()).containsExactly("a@example.com");
        assertThat(statusByEmail(run)).isEqualTo(Map.of(
                "a@example.com", DeliveryStatus.SENT,
                "b@example.com", DeliveryStatus.PENDING,
                "c@example.com", DeliveryStatus.PENDING));
    }

    @Test
    void 메일_서비스가_RuntimeException을_던져도_그_행만_실패이고_나머지는_발송된다() {
        active("a@example.com");
        active("boom@example.com");
        active("c@example.com");
        DailyRun run = preparedRun(false);
        mail.beforeSend(to -> {
            if (to.equals("boom@example.com")) {
                throw new IllegalStateException("boom@example.com 렌더링 중 오류");
            }
        });

        SendStep.Result result = sendStep.run(run.getId());

        assertThat(mail.sent()).containsExactly("a@example.com", "c@example.com");
        assertThat(result).isEqualTo(new SendStep.Result(2, 1, 0));
        assertThat(statusByEmail(run)).isEqualTo(Map.of(
                "a@example.com", DeliveryStatus.SENT,
                "boom@example.com", DeliveryStatus.FAILED,
                "c@example.com", DeliveryStatus.SENT));
        Delivery failed = deliveriesOf(run).stream()
                .filter(d -> d.getStatus() == DeliveryStatus.FAILED).findFirst().orElseThrow();
        // 실패 사유에 이메일 주소를 남기지 않는다 (02-architecture.md §4.3)
        assertThat(failed.getFailureReason()).isEqualTo("IllegalStateException").doesNotContain("@");
        assertThat(failed.getSentAt()).isNull();

        sendStep.run(run.getId()); // 실패 행은 다시 보내지 않는다
        assertThat(mail.sent()).containsExactly("a@example.com", "c@example.com");
    }

    @Test
    void MailSendException도_그_행만_실패다() {
        active("a@example.com");
        active("b@example.com");
        DailyRun run = preparedRun(false);
        mail.beforeSend(to -> {
            if (to.equals("a@example.com")) {
                throw new MailSendException("정기 메일을 보내지 못했습니다.", new RuntimeException("x"));
            }
        });

        SendStep.Result result = sendStep.run(run.getId());

        assertThat(result).isEqualTo(new SendStep.Result(1, 1, 0));
        assertThat(statusByEmail(run)).isEqualTo(Map.of(
                "a@example.com", DeliveryStatus.FAILED, "b@example.com", DeliveryStatus.SENT));
        assertThat(deliveriesOf(run).stream().map(Delivery::getFailureReason))
                .contains("정기 메일을 보내지 못했습니다. (MailSendException ← RuntimeException)");
    }

    @Test
    void 미리보기_발송이_실패하면_운영자_행이_실패이고_다시_보내지_않는다() {
        DailyRun run = preparedRun(true);
        mail.beforeSend(to -> {
            throw new RuntimeException("down");
        });

        assertThat(sendStep.run(run.getId())).isEqualTo(new SendStep.Result(0, 1, 0));
        mail.beforeSend(to -> {});
        assertThat(sendStep.run(run.getId())).isEqualTo(new SendStep.Result(0, 0, 0));

        assertThat(mail.sent()).isEmpty();
        assertThat(deliveriesOf(run)).singleElement()
                .satisfies(d -> assertThat(d.getStatus()).isEqualTo(DeliveryStatus.FAILED));
    }

    // ── 도우미 ─────────────────────────────────────────────────────────────

    /** 준비 단계가 끝난(preview 고정) 오늘 run. 소개 행이 없어도 내용 조립은 된다. */
    private DailyRun preparedRun(boolean preview) {
        DailyRun run = new DailyRun(TODAY, DailyRunStatus.READY, NOW);
        run.setPreview(preview);
        return runs.save(run);
    }

    private Subscriber active(String email) {
        Subscriber s = new Subscriber(email, "unsub-" + email, NOW);
        s.setStatus(SubscriberStatus.ACTIVE);
        s.setActivatedAt(NOW);
        return subscribers.save(s);
    }

    private Subscriber pending(String email) {
        return subscribers.save(new Subscriber(email, "unsub-" + email, NOW));
    }

    private static Delivery withStatus(Delivery d, DeliveryStatus status) {
        d.setStatus(status);
        return d;
    }

    private List<Delivery> deliveriesOf(DailyRun run) {
        return deliveries.findAll().stream()
                .filter(d -> d.getRun().getId().equals(run.getId()))
                .toList();
    }

    private Map<String, DeliveryStatus> statusByEmail(DailyRun run) {
        return jdbc.query("select s.email, d.status from delivery d join subscriber s on s.id = d.subscriber_id"
                                + " where d.run_id = ?",
                        (rs, i) -> Map.entry(rs.getString(1), DeliveryStatus.valueOf(rs.getString(2))), run.getId())
                .stream()
                .collect(Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue));
    }
}
