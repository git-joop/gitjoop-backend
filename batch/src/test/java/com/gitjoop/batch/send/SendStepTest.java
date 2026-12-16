package com.gitjoop.batch.send;

import static com.gitjoop.batch.send.FakeDailyMailService.OPERATOR;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.gitjoop.batch.support.Pauser;
import com.gitjoop.core.config.GitjoopProperties;
import com.gitjoop.core.delivery.Delivery;
import com.gitjoop.core.delivery.DeliveryRepository;
import com.gitjoop.core.delivery.DeliveryStatus;
import com.gitjoop.core.delivery.RecipientKind;
import com.gitjoop.core.digest.DigestService;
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
import com.gitjoop.core.view.DigestView;
import com.gitjoop.mail.send.MailRateLimitedException;
import com.gitjoop.mail.send.MailSendException;
import jakarta.persistence.EntityManager;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CancellationException;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Collectors;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * BE-013 발송 단계 수용 기준을 실제 DB(postgres:18, Flyway V1)로 확인한다. 행마다 커밋하므로 테스트 트랜잭션을 쓰지 않는다.
 *
 * <p>설정값 {@code gitjoop.mail.preview-mode}는 일부러 {@code false}로 둔다. 미리보기 날({@code daily_run.preview = true})에도
 * 발송 단계가 설정값이 아니라 준비 단계에서 고정한 값을 따르는지 보기 위해서다.
 */
@SpringBootTest(
        classes = SendTestApplication.class,
        properties = {
            TestGitjoopProperties.PUBLIC_BASE_URL,
            TestGitjoopProperties.OPERATOR_ADDRESS,
            TestGitjoopProperties.FROM_ADDRESS,
            "gitjoop.mail.preview-mode=false",
            "spring.jpa.hibernate.ddl-auto=validate"
        })
@Import(PostgresContainerConfiguration.class)
class SendStepTest {

    static final LocalDate TODAY = LocalDate.of(2026, 11, 30);
    static final Instant NOW = SendTestApplication.NOW;

    @Autowired
    SendStep sendStep;

    @Autowired
    PrepareStep prepareStep;

    @Autowired
    FakeDailyMailService mail;

    @Autowired
    FakePauser pauser;

    @Autowired
    ObjectProvider<Pauser> pausers;

    @Autowired
    GitjoopProperties properties;

    @Autowired
    DailyRunRepository runs;

    @Autowired
    SubscriberRepository subscribers;

    @Autowired
    DeliveryRepository deliveries;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    TransactionTemplate tx;

    @Autowired
    DigestService digests;

    @Autowired
    EntityManager em;

    @Autowired
    Clock clock;

    @Autowired
    PlatformTransactionManager transactionManager;

    @BeforeEach
    void clean() {
        new DatabaseCleaner(jdbc).clean();
        mail.reset();
        pauser.reset();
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
        assertThat(statusByEmail(run))
                .isEqualTo(Map.of(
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

    @Test
    void 메일_내용을_만들지_못하면_발송_행을_만들지_않아_다시_실행하면_모두_보낸다() {
        active("a@example.com");
        active("b@example.com");
        DailyRun run = preparedRun(false);
        DigestService broken = new DigestService(null, null, null) {
            @Override
            public DigestView build(DailyRun r) {
                throw new IllegalStateException("테스트: 내용 조립 실패");
            }
        };
        SendStep failing = new DefaultSendStep(
                runs, broken, mail, deliveries, subscribers, em, clock, transactionManager, pausers, properties);

        assertThatThrownBy(() -> failing.run(run.getId())).isInstanceOf(IllegalStateException.class);
        assertThat(deliveriesOf(run)).isEmpty();
        assertThat(mail.attempts()).isEmpty();

        assertThat(sendStep.run(run.getId())).isEqualTo(new SendStep.Result(2, 0, 0));
        assertThat(mail.sent()).containsExactly("a@example.com", "b@example.com");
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
            DeliveryBuilder.forSubscriber(managed, a, NOW)
                    .status(DeliveryStatus.SENDING)
                    .save(em);
            DeliveryBuilder.forSubscriber(managed, b, NOW)
                    .status(DeliveryStatus.FAILED)
                    .save(em);
            deliveries.save(Delivery.forSubscriber(managed, c, NOW));
        });

        SendStep.Result result = sendStep.run(run.getId());

        assertThat(mail.sent()).containsExactly("c@example.com");
        assertThat(result).isEqualTo(new SendStep.Result(1, 0, 0));
        assertThat(statusByEmail(run))
                .isEqualTo(Map.of(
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
        assertThat(statusByEmail(run))
                .isEqualTo(Map.of(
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
        assertThat(statusByEmail(run))
                .isEqualTo(Map.of(
                        "a@example.com", DeliveryStatus.SENT,
                        "boom@example.com", DeliveryStatus.FAILED,
                        "c@example.com", DeliveryStatus.SENT));
        Delivery failed = deliveriesOf(run).stream()
                .filter(d -> d.getStatus() == DeliveryStatus.FAILED)
                .findFirst()
                .orElseThrow();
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
        assertThat(statusByEmail(run))
                .isEqualTo(Map.of("a@example.com", DeliveryStatus.FAILED, "b@example.com", DeliveryStatus.SENT));
        assertThat(deliveriesOf(run).stream().map(Delivery::getFailureReason))
                .contains("정기 메일을 보내지 못했습니다. (MailSendException ← RuntimeException)");
        // 429가 아닌 MailSendException은 다시 보내지 않는다 (BE-020)
        assertThat(mail.attempts()).containsExactly("a@example.com", "b@example.com");
    }

    @Test
    void 발송_실패_사유는_LogSafe_형식이라_원인이_깊어도_자르지_않는다() {
        // BE-028: 깊이 5에서 자르던 복사본 대신 LogSafe.describe를 쓴다(02-architecture.md §4.3)
        active("a@example.com");
        DailyRun run = preparedRun(false);
        mail.beforeSend(to -> {
            throw new MailSendException(
                    "a@example.com",
                    new IllegalStateException(
                            "a@example.com",
                            new IllegalArgumentException(
                                    "a@example.com",
                                    new UnsupportedOperationException(
                                            "a@example.com",
                                            new UncheckedIOException(
                                                    "a@example.com", new IOException("a@example.com"))))));
        });

        sendStep.run(run.getId());

        assertThat(deliveriesOf(run).stream().map(Delivery::getFailureReason))
                .containsExactly(
                        "정기 메일을 보내지 못했습니다. (MailSendException ← IllegalStateException ← IllegalArgumentException"
                                + " ← UnsupportedOperationException ← UncheckedIOException ← IOException)");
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
        assertThat(deliveriesOf(run))
                .singleElement()
                .satisfies(d -> assertThat(d.getStatus()).isEqualTo(DeliveryStatus.FAILED));
    }

    // ── BE-020: 429는 같은 자리에서 다시 보냄, 발송 속도 ─────────────────────────────

    /** {@code to}에게 처음 {@code times}번은 429({@code retryAfter}, null이면 헤더 없음)로 답한다. */
    private void rateLimit(String to, int times, Duration retryAfter) {
        AtomicInteger left = new AtomicInteger(times);
        mail.beforeSend(t -> {
            if (t.equals(to) && left.getAndDecrement() > 0) {
                throw new MailRateLimitedException(
                        "Resend 발송 요청이 실패했습니다: HTTP 429 rate_limit_exceeded", retryAfter, new RuntimeException("429"));
            }
        });
    }

    @Test
    void 구독자가_429를_2번_받고_3번째에_성공하면_보냄이고_성공한_발송은_1번이며_Retry_After만큼_기다렸다() {
        active("a@example.com");
        DailyRun run = preparedRun(false);
        rateLimit("a@example.com", 2, Duration.ofSeconds(3));

        SendStep.Result result = sendStep.run(run.getId());

        assertThat(result).isEqualTo(new SendStep.Result(1, 0, 0));
        assertThat(mail.sent()).containsExactly("a@example.com");
        assertThat(mail.attempts()).containsExactly("a@example.com", "a@example.com", "a@example.com");
        assertThat(statusByEmail(run)).isEqualTo(Map.of("a@example.com", DeliveryStatus.SENT));
        assertThat(pauser.pauses()).containsExactly(Duration.ofSeconds(3), Duration.ofSeconds(3));
    }

    @Test
    void 구독자가_429를_4번_연속_받으면_그_행은_실패이고_다음_구독자_발송은_계속된다() {
        active("a@example.com");
        active("b@example.com");
        DailyRun run = preparedRun(false);
        rateLimit("a@example.com", 4, Duration.ofSeconds(1));

        SendStep.Result result = sendStep.run(run.getId());

        assertThat(result).isEqualTo(new SendStep.Result(1, 1, 0));
        assertThat(mail.attempts())
                .containsExactly("a@example.com", "a@example.com", "a@example.com", "a@example.com", "b@example.com");
        assertThat(mail.sent()).containsExactly("b@example.com");
        assertThat(statusByEmail(run))
                .isEqualTo(Map.of("a@example.com", DeliveryStatus.FAILED, "b@example.com", DeliveryStatus.SENT));
        Delivery failed = deliveriesOf(run).stream()
                .filter(d -> d.getStatus() == DeliveryStatus.FAILED)
                .findFirst()
                .orElseThrow();
        assertThat(failed.getFailureReason())
                .startsWith("정기 메일을 보내지 못했습니다. (MailRateLimitedException")
                .doesNotContain("@");
    }

    @Test
    void Retry_After가_60초면_10초만_기다린다() {
        active("a@example.com");
        DailyRun run = preparedRun(false);
        rateLimit("a@example.com", 1, Duration.ofSeconds(60));

        sendStep.run(run.getId());

        assertThat(pauser.pauses()).containsExactly(Duration.ofSeconds(10));
        assertThat(mail.sent()).containsExactly("a@example.com");
    }

    @Test
    void Retry_After가_없으면_1초_기다린다() {
        active("a@example.com");
        DailyRun run = preparedRun(false);
        rateLimit("a@example.com", 1, null);

        sendStep.run(run.getId());

        assertThat(pauser.pauses()).containsExactly(Duration.ofSeconds(1));
        assertThat(mail.sent()).containsExactly("a@example.com");
    }

    @Test
    void 미리보기_발송도_429면_같은_자리에서_다시_보낸다() {
        DailyRun run = preparedRun(true);
        rateLimit(OPERATOR, 1, Duration.ofSeconds(2));

        assertThat(sendStep.run(run.getId())).isEqualTo(new SendStep.Result(1, 0, 0));

        assertThat(mail.sent()).containsExactly(OPERATOR);
        assertThat(pauser.pauses()).containsExactly(Duration.ofSeconds(2));
        assertThat(deliveriesOf(run))
                .singleElement()
                .satisfies(d -> assertThat(d.getStatus()).isEqualTo(DeliveryStatus.SENT));
    }

    @Test
    void 미리보기_발송이_429를_4번_받으면_실패이고_미리보기_고정_문구를_남긴다() {
        DailyRun run = preparedRun(true);
        rateLimit(OPERATOR, 4, null);

        assertThat(sendStep.run(run.getId())).isEqualTo(new SendStep.Result(0, 1, 0));

        assertThat(mail.attempts()).hasSize(4);
        assertThat(deliveriesOf(run)).singleElement().satisfies(d -> {
            assertThat(d.getStatus()).isEqualTo(DeliveryStatus.FAILED);
            assertThat(d.getFailureReason()).startsWith("미리보기 메일을 보내지 못했습니다. (MailRateLimitedException");
        });
    }

    @Test
    void 기다리는_중_인터럽트되면_그_행은_보내는_중으로_남고_남은_대기_행은_그대로다() {
        active("a@example.com");
        active("b@example.com");
        active("c@example.com");
        DailyRun run = preparedRun(false);
        rateLimit("a@example.com", 1, Duration.ofSeconds(3));
        pauser.interruptNextPause();

        try {
            assertThatThrownBy(() -> sendStep.run(run.getId())).isInstanceOf(CancellationException.class);
            assertThat(Thread.currentThread().isInterrupted()).isTrue(); // 인터럽트 표시는 그대로 둔다
        } finally {
            Thread.interrupted();
        }

        assertThat(mail.attempts()).containsExactly("a@example.com");
        assertThat(mail.sent()).isEmpty();
        assertThat(statusByEmail(run))
                .isEqualTo(Map.of(
                        "a@example.com", DeliveryStatus.SENDING,
                        "b@example.com", DeliveryStatus.PENDING,
                        "c@example.com", DeliveryStatus.PENDING));

        sendStep.run(run.getId()); // 다시 불려도 "보내는 중" 행은 다시 보내지 않는다
        assertThat(mail.sent()).containsExactly("b@example.com", "c@example.com");
    }

    @Test
    void 발송_속도_대기_중_인터럽트되면_다음_행은_보내는_중이_아니라_대기로_남는다() {
        active("a@example.com");
        active("b@example.com");
        DailyRun run = preparedRun(false);
        pauser.interruptNextPause();

        try {
            assertThatThrownBy(() -> sendStep.run(run.getId())).isInstanceOf(CancellationException.class);
        } finally {
            Thread.interrupted();
        }

        assertThat(mail.sent()).containsExactly("a@example.com");
        assertThat(statusByEmail(run))
                .isEqualTo(Map.of("a@example.com", DeliveryStatus.SENT, "b@example.com", DeliveryStatus.PENDING));

        sendStep.run(run.getId());
        assertThat(mail.sent()).containsExactly("a@example.com", "b@example.com");
    }

    @Test
    void 초당_2통이면_연속한_두_호출_사이에_500ms_이상_기다린다() {
        SendStep twoPerSecond = new DefaultSendStep(
                runs,
                digests,
                mail,
                deliveries,
                subscribers,
                em,
                clock,
                transactionManager,
                pausers,
                TestGitjoopProperties.bind("gitjoop.send.max-per-second=2", "gitjoop.send.rate-limit-retries=3"));
        List<Long> callTimes = sendThreeWithOneRateLimit(twoPerSecond);

        assertGapsAtLeast(callTimes, Duration.ofMillis(500));
        assertThat(pauser.pauses()).contains(Duration.ofMillis(500));
    }

    @Test
    void 설정이_없으면_초당_5통이라_호출_사이에_200ms_이상_기다린다() {
        // Resend 기본 한도는 팀당 초당 10요청이고, 기본값은 그 절반으로 여유를 둔다.
        List<Long> callTimes = sendThreeWithOneRateLimit(sendStep);

        assertGapsAtLeast(callTimes, Duration.ofMillis(200));
        assertThat(pauser.pauses()).contains(Duration.ofMillis(200)).doesNotContain(Duration.ofMillis(500));
    }

    /** 구독자 3명에게 보내며 b의 첫 호출만 429(Retry-After 0초)로 답한다. 메일 서비스 호출 시각(가짜 시계)을 돌려준다. */
    private List<Long> sendThreeWithOneRateLimit(SendStep step) {
        active("a@example.com");
        active("b@example.com");
        active("c@example.com");
        DailyRun run = preparedRun(false);
        List<Long> callTimes = new ArrayList<>();
        AtomicInteger bLeft = new AtomicInteger(1);
        mail.beforeSend(to -> {
            callTimes.add(pauser.nanoTime());
            if (to.equals("b@example.com") && bLeft.getAndDecrement() > 0) {
                // 429 재시도(Retry-After 0초)도 간격에 포함된다
                throw new MailRateLimitedException("429", Duration.ZERO, null);
            }
        });

        step.run(run.getId());

        assertThat(mail.sent()).containsExactly("a@example.com", "b@example.com", "c@example.com");
        assertThat(callTimes).hasSize(4);
        return callTimes;
    }

    private static void assertGapsAtLeast(List<Long> callTimes, Duration gap) {
        for (int i = 1; i < callTimes.size(); i++) {
            assertThat(Duration.ofNanos(callTimes.get(i) - callTimes.get(i - 1)))
                    .isGreaterThanOrEqualTo(gap);
        }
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

    private List<Delivery> deliveriesOf(DailyRun run) {
        return deliveries.findAll().stream()
                .filter(d -> d.getRun().getId().equals(run.getId()))
                .toList();
    }

    private Map<String, DeliveryStatus> statusByEmail(DailyRun run) {
        return jdbc
                .query(
                        "select s.email, d.status from delivery d join subscriber s on s.id = d.subscriber_id"
                                + " where d.run_id = ?",
                        (rs, i) -> Map.entry(rs.getString(1), DeliveryStatus.valueOf(rs.getString(2))),
                        run.getId())
                .stream()
                .collect(Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue));
    }
}
