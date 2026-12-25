package com.gitjoop.batch.send;

import static com.gitjoop.batch.send.FakeDailyMailService.OPERATOR;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.AdditionalAnswers.delegatesTo;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;

import com.gitjoop.batch.schedule.DailyRunTransitions;
import com.gitjoop.batch.schedule.DailyRunTransitions.SendFinish;
import com.gitjoop.batch.support.Pauser;
import com.gitjoop.core.config.GitjoopProperties;
import com.gitjoop.core.delivery.Delivery;
import com.gitjoop.core.delivery.DeliveryRepository;
import com.gitjoop.core.delivery.DeliveryStatus;
import com.gitjoop.core.delivery.RecipientKind;
import com.gitjoop.core.delivery.SendQuota;
import com.gitjoop.core.digest.DigestService;
import com.gitjoop.core.run.DailyRun;
import com.gitjoop.core.run.DailyRunRepository;
import com.gitjoop.core.run.DailyRunStatus;
import com.gitjoop.core.subscription.Subscriber;
import com.gitjoop.core.subscription.SubscriberRepository;
import com.gitjoop.core.subscription.SubscriberStatus;
import com.gitjoop.core.testsupport.DatabaseCleaner;
import com.gitjoop.core.testsupport.DeliveryBuilder;
import com.gitjoop.core.testsupport.MutableClock;
import com.gitjoop.core.testsupport.PostgresContainerConfiguration;
import com.gitjoop.core.testsupport.TestGitjoopProperties;
import com.gitjoop.core.trending.TrendingSnapshotRepository;
import com.gitjoop.core.view.DigestView;
import com.gitjoop.mail.send.MailQuotaExceededException;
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
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BooleanSupplier;
import java.util.stream.Collectors;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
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

    @Autowired
    TrendingSnapshotRepository snapshots;

    @AfterEach
    void restore() {
        restoreDeliveryUpdates();
    }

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
        DigestService broken = new DigestService(null, null, null, null, null) {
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

    // ── BE-113: 대상을 정할 때 구독자 행 잠금 ──────────────────────────────────

    @Test
    void 대상을_읽은_뒤의_삭제는_발송_행이_커밋될_때까지_기다리고_나머지는_모두_1통씩_받는다() throws Exception {
        active("a@example.com");
        Subscriber b = active("b@example.com");
        active("c@example.com");
        DailyRun run = preparedRun(false);
        try (ExecutorService other = Executors.newSingleThreadExecutor()) {
            AtomicReference<Future<Integer>> deletion = new AtomicReference<>();
            AtomicBoolean waited = new AtomicBoolean();
            CountDownLatch sending = new CountDownLatch(1); // 삭제는 대기 행을 읽은 뒤(첫 메일 때) 커밋한다
            SubscriberRepository readThenDelete = mock(SubscriberRepository.class, delegatesTo(subscribers));
            doAnswer(inv -> {
                        List<Subscriber> read =
                                subscribers.findRecipientsOfRun(inv.getArgument(0), inv.<Long>getArgument(1));
                        deletion.set(other.submit(() -> tx.execute(s -> {
                            int count = subscribers.deleteByUnsubscribeToken(b.getUnsubscribeToken());
                            awaitLatch(sending);
                            return count;
                        })));
                        waited.set(awaitBlockedByThisTransaction(
                                () -> deletion.get().isDone()));
                        return read;
                    })
                    .when(readThenDelete)
                    .findRecipientsOfRun(any(), anyLong());
            mail.beforeSend(to -> {
                sending.countDown();
                try {
                    assertThat(deletion.get().get(10, TimeUnit.SECONDS)).isEqualTo(1);
                } catch (Exception e) {
                    throw new IllegalStateException(e);
                }
            });

            SendStep.Result result = stepWith(readThenDelete).run(run.getId());

            assertThat(waited).as("삭제가 커밋을 기다림").isTrue();
            assertThat(result).isEqualTo(new SendStep.Result(2, 0, 1));
        }
        assertThat(mail.attempts()).containsExactly("a@example.com", "c@example.com");
        assertThat(statusByEmail(run))
                .isEqualTo(Map.of("a@example.com", DeliveryStatus.SENT, "c@example.com", DeliveryStatus.SENT));
    }

    @Test
    void 삭제가_먼저_커밋되면_그_구독자의_발송_행은_없고_나머지는_모두_받는다() throws Exception {
        active("a@example.com");
        Subscriber b = active("b@example.com");
        active("c@example.com");
        DailyRun run = preparedRun(false);
        CountDownLatch deleted = new CountDownLatch(1);
        try (ExecutorService other = Executors.newSingleThreadExecutor()) {
            Future<Boolean> deletion = other.submit(() -> tx.execute(s -> {
                subscribers.deleteByUnsubscribeToken(b.getUnsubscribeToken());
                deleted.countDown();
                return awaitBlockedByThisTransaction(() -> false);
            }));
            assertThat(deleted.await(10, TimeUnit.SECONDS)).isTrue();

            SendStep.Result result = sendStep.run(run.getId());

            assertThat(deletion.get(10, TimeUnit.SECONDS))
                    .as("대상 읽기가 삭제의 커밋을 기다림")
                    .isTrue();
            assertThat(result).isEqualTo(new SendStep.Result(2, 0, 0));
        }
        assertThat(mail.attempts()).containsExactly("a@example.com", "c@example.com");
        assertThat(statusByEmail(run)).containsOnlyKeys("a@example.com", "c@example.com");
    }

    private static void awaitLatch(CountDownLatch latch) {
        try {
            assertThat(latch.await(10, TimeUnit.SECONDS)).isTrue();
        } catch (InterruptedException e) {
            throw new IllegalStateException(e);
        }
    }

    /** 다른 연결이 지금 트랜잭션의 잠금을 기다리게 될 때까지 본다. {@code giveUp}이거나 10초가 지나면 {@code false}. */
    private boolean awaitBlockedByThisTransaction(BooleanSupplier giveUp) {
        long until = System.nanoTime() + Duration.ofSeconds(10).toNanos();
        while (System.nanoTime() - until < 0) {
            if (Boolean.TRUE.equals(jdbc.queryForObject(
                    "select exists (select 1 from pg_locks l where not l.granted"
                            + " and pg_backend_pid() = any (pg_blocking_pids(l.pid)))",
                    Boolean.class))) {
                return true;
            }
            if (giveUp.getAsBoolean()) {
                return false;
            }
        }
        return false;
    }

    private SendStep stepWith(SubscriberRepository subscriberRepository) {
        return new DefaultSendStep(
                runs,
                digests,
                mail,
                deliveries,
                subscriberRepository,
                em,
                clock,
                transactionManager,
                pausers,
                properties);
    }

    // ── BE-113: 저장하지 못한 결과 다시 쓰기 ───────────────────────────────────

    /** {@code condition}을 어기는 발송 행 갱신이 DB 오류가 되게 한다. */
    private void failDeliveryUpdatesUnless(String condition) {
        jdbc.execute("alter table delivery add constraint test_save_fails check (" + condition + ") not valid");
    }

    private void restoreDeliveryUpdates() {
        jdbc.execute("alter table delivery drop constraint if exists test_save_fails");
    }

    private long saveRetries() {
        return pauser.pauses().stream()
                .filter(DefaultSendStep.SAVE_RETRY_INTERVAL::equals)
                .count();
    }

    @Test
    void 보냄_기록이_2번_실패해도_메일은_3통만_나가고_끝나면_모두_SENT이며_메시지_ID가_있다() {
        active("a@example.com");
        active("b@example.com");
        active("c@example.com");
        DailyRun run = preparedRun(false);
        failDeliveryUpdatesUnless("message_id <> 'msg-2'");
        pauser.onPause(d -> {
            if (saveRetries() == 2) {
                restoreDeliveryUpdates();
            }
        });

        SendStep.Result result = sendStep.run(run.getId());

        assertThat(result).isEqualTo(new SendStep.Result(3, 0, 0));
        assertThat(saveRetries()).isEqualTo(2);
        assertThat(mail.attempts()).containsExactly("a@example.com", "b@example.com", "c@example.com");
        assertThat(deliveriesOf(run)).hasSize(3).allSatisfy(d -> {
            assertThat(d.getStatus()).isEqualTo(DeliveryStatus.SENT);
            assertThat(d.getSentAt()).isEqualTo(NOW);
        });
        assertThat(deliveriesOf(run))
                .extracting(Delivery::getMessageId)
                .containsExactlyInAnyOrder("msg-1", "msg-2", "msg-3");
    }

    @Test
    void 실패_기록을_저장하지_못해도_다시_써서_이유와_함께_FAILED가_되고_메일은_다시_보내지_않는다() {
        active("a@example.com");
        active("b@example.com");
        DailyRun run = preparedRun(false);
        mail.beforeSend(to -> {
            if (to.equals("a@example.com")) {
                throw new IllegalStateException("깨짐");
            }
        });
        failDeliveryUpdatesUnless("failure_reason is null");
        pauser.onPause(d -> {
            if (saveRetries() == 1) {
                restoreDeliveryUpdates();
            }
        });

        assertThat(sendStep.run(run.getId())).isEqualTo(new SendStep.Result(1, 1, 0));

        assertThat(mail.attempts()).containsExactly("a@example.com", "b@example.com");
        assertThat(statusByEmail(run))
                .isEqualTo(Map.of("a@example.com", DeliveryStatus.FAILED, "b@example.com", DeliveryStatus.SENT));
        assertThat(deliveriesOf(run)).extracting(Delivery::getFailureReason).contains("IllegalStateException");
    }

    @Test
    void 기록이_10분_동안_계속_실패하면_예외로_끝나고_그날은_중단으로_끝난다() {
        active("a@example.com");
        active("b@example.com");
        DailyRun run = preparedRun(false);
        failDeliveryUpdatesUnless("message_id <> 'msg-1'");

        assertThatThrownBy(() -> sendStep.run(run.getId())).isInstanceOf(IllegalStateException.class);

        assertThat(saveRetries()).isEqualTo(60);
        assertThat(mail.attempts()).containsExactly("a@example.com", "b@example.com");
        assertThat(statusByEmail(run))
                .isEqualTo(Map.of("a@example.com", DeliveryStatus.SENDING, "b@example.com", DeliveryStatus.SENT));

        jdbc.update("update daily_run set status = 'SENDING' where id = ?", run.getId());
        DailyRunTransitions transitions = new DailyRunTransitions(runs, snapshots, deliveries, em, transactionManager);
        assertThat(transitions.finishSend(run.getId(), false, NOW).finish()).isEqualTo(SendFinish.INTERRUPTED);
        assertThat(runs.findById(run.getId()).orElseThrow().isSendInterrupted()).isTrue();
    }

    @Test
    void 기록을_다시_쓰려고_기다리는_중_인터럽트되면_CancellationException이고_메일은_1통이다() {
        active("a@example.com");
        DailyRun run = preparedRun(false);
        failDeliveryUpdatesUnless("message_id <> 'msg-1'");
        pauser.interruptNextPause();

        try {
            assertThatThrownBy(() -> sendStep.run(run.getId())).isInstanceOf(CancellationException.class);
            assertThat(Thread.currentThread().isInterrupted()).isTrue();
        } finally {
            Thread.interrupted();
        }

        assertThat(mail.attempts()).containsExactly("a@example.com");
        assertThat(statusByEmail(run)).isEqualTo(Map.of("a@example.com", DeliveryStatus.SENDING));
    }

    @Test
    void 다시_써도_보낸_시각은_메일이_나간_때다() {
        active("a@example.com");
        DailyRun run = preparedRun(false);
        MutableClock moving = new MutableClock(NOW);
        failDeliveryUpdatesUnless("message_id <> 'msg-1'");
        pauser.onPause(d -> {
            moving.advance(d);
            if (saveRetries() == 2) {
                restoreDeliveryUpdates();
            }
        });

        stepWith(deliveries, moving).run(run.getId());

        assertThat(deliveriesOf(run))
                .singleElement()
                .satisfies(d -> assertThat(d.getSentAt()).isEqualTo(NOW));
    }

    @Test
    void 다시_쓰는_한_바퀴_도중에_10분이_지나면_남은_행은_쓰지_않고_예외로_끝난다() {
        active("a@example.com");
        active("b@example.com");
        DailyRun run = preparedRun(false);
        AtomicInteger saves = new AtomicInteger();
        DeliveryRepository slow = failingSaves(saves, () -> {
            if (saves.get() == 3) {
                pause(DefaultSendStep.SAVE_RETRY_LIMIT);
            }
        });

        assertThatThrownBy(() -> stepWith(slow, clock).run(run.getId())).isInstanceOf(IllegalStateException.class);

        assertThat(saves).hasValue(3);
    }

    @Test
    void 다시_쓰는_한_바퀴_도중에_인터럽트되면_남은_행은_쓰지_않고_CancellationException이다() {
        active("a@example.com");
        active("b@example.com");
        DailyRun run = preparedRun(false);
        AtomicInteger saves = new AtomicInteger();
        DeliveryRepository interrupting = failingSaves(saves, () -> {
            if (saves.get() == 3) {
                Thread.currentThread().interrupt();
            }
        });

        try {
            assertThatThrownBy(() -> stepWith(interrupting, clock).run(run.getId()))
                    .isInstanceOf(CancellationException.class);
        } finally {
            Thread.interrupted();
        }

        assertThat(saves).hasValue(3);
        assertThat(saveRetries()).isEqualTo(1);
    }

    /** "보냄" 기록이 늘 실패하는 리포지토리. 부른 횟수를 세고 실패하기 전에 {@code before}를 한다. */
    private DeliveryRepository failingSaves(AtomicInteger saves, Runnable before) {
        DeliveryRepository failing = mock(DeliveryRepository.class, delegatesTo(deliveries));
        doAnswer(inv -> {
                    saves.incrementAndGet();
                    before.run();
                    throw new IllegalStateException("테스트: 저장 실패");
                })
                .when(failing)
                .markSent(anyLong(), any(), any(), any());
        return failing;
    }

    private void pause(Duration duration) {
        try {
            pauser.pause(duration);
        } catch (InterruptedException e) {
            throw new IllegalStateException(e);
        }
    }

    private SendStep stepWith(DeliveryRepository deliveryRepository, Clock stepClock) {
        return new DefaultSendStep(
                runs,
                digests,
                mail,
                deliveryRepository,
                subscribers,
                em,
                stepClock,
                transactionManager,
                pausers,
                properties);
    }

    // ── BE-114: 하루·한 달 발송 한도 ─────────────────────────────────────────

    private static MailQuotaExceededException quotaExceeded(SendQuota quota) {
        return new MailQuotaExceededException("Resend 발송 요청이 실패했습니다: HTTP 429", quota, new RuntimeException("429"));
    }

    private Map<String, String> reasonByEmail(DailyRun run) {
        return jdbc
                .query(
                        "select s.email, d.failure_reason from delivery d join subscriber s on s.id = d.subscriber_id"
                                + " where d.run_id = ? and d.status = 'FAILED'",
                        (rs, i) -> Map.entry(rs.getString(1), rs.getString(2)),
                        run.getId())
                .stream()
                .collect(Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue));
    }

    private void fiveActive() {
        for (String name : List.of("a", "b", "c", "d", "e")) {
            active(name + "@example.com");
        }
    }

    @ParameterizedTest
    @EnumSource(SendQuota.class)
    void 다섯_명_중_3번째에서_한도를_넘으면_다시_보내지_않고_남은_행도_시도하지_않으며_3행이_한도_문구로_실패다(SendQuota quota) {
        fiveActive();
        DailyRun run = preparedRun(false);
        mail.beforeSend(to -> {
            if (to.equals("c@example.com")) {
                throw quotaExceeded(quota);
            }
        });

        SendStep.Result result = sendStep.run(run.getId());

        assertThat(result).isEqualTo(new SendStep.Result(2, 3, 0));
        assertThat(mail.attempts()).containsExactly("a@example.com", "b@example.com", "c@example.com");
        assertThat(statusByEmail(run))
                .isEqualTo(Map.of(
                        "a@example.com", DeliveryStatus.SENT,
                        "b@example.com", DeliveryStatus.SENT,
                        "c@example.com", DeliveryStatus.FAILED,
                        "d@example.com", DeliveryStatus.FAILED,
                        "e@example.com", DeliveryStatus.FAILED));
        String reason = quota == SendQuota.DAILY ? "하루 발송 한도를 넘어 보내지 않았습니다." : "한 달 발송 한도를 넘어 보내지 않았습니다.";
        assertThat(reasonByEmail(run))
                .isEqualTo(Map.of("c@example.com", reason, "d@example.com", reason, "e@example.com", reason));
    }

    @Test
    void 초당_한도_429로_다시_보내는_중_한도_초과가_오면_멈춘다() {
        active("a@example.com");
        active("b@example.com");
        DailyRun run = preparedRun(false);
        AtomicInteger calls = new AtomicInteger();
        mail.beforeSend(to -> {
            if (calls.incrementAndGet() == 1) {
                throw new MailRateLimitedException("429", null, new RuntimeException("429"));
            }
            throw quotaExceeded(SendQuota.DAILY);
        });

        assertThat(sendStep.run(run.getId())).isEqualTo(new SendStep.Result(0, 2, 0));

        assertThat(mail.attempts()).containsExactly("a@example.com", "a@example.com");
        assertThat(reasonByEmail(run).values()).containsOnly(SendQuota.DAILY.failureReason());
    }

    @Test
    void 한도_전에_다른_이유로_실패한_행의_이유는_그대로다() {
        active("a@example.com");
        active("b@example.com");
        active("c@example.com");
        DailyRun run = preparedRun(false);
        mail.beforeSend(to -> {
            if (to.equals("a@example.com")) {
                throw new IllegalStateException("깨짐");
            }
            throw quotaExceeded(SendQuota.DAILY);
        });

        sendStep.run(run.getId());

        assertThat(reasonByEmail(run))
                .isEqualTo(Map.of(
                        "a@example.com", "IllegalStateException",
                        "b@example.com", SendQuota.DAILY.failureReason(),
                        "c@example.com", SendQuota.DAILY.failureReason()));
    }

    @Test
    void 미리보기_발송이_한도를_넘으면_운영자_행이_한도_문구로_실패다() {
        DailyRun run = preparedRun(true);
        mail.beforeSend(to -> {
            throw quotaExceeded(SendQuota.DAILY);
        });

        assertThat(sendStep.run(run.getId())).isEqualTo(new SendStep.Result(0, 1, 0));

        assertThat(mail.attempts()).containsExactly(OPERATOR);
        assertThat(deliveriesOf(run)).singleElement().satisfies(d -> {
            assertThat(d.getStatus()).isEqualTo(DeliveryStatus.FAILED);
            assertThat(d.getFailureReason()).isEqualTo(SendQuota.DAILY.failureReason());
        });
    }

    @Test
    void 한도_초과_기록을_저장하지_못해도_다시_써서_모두_실패가_되고_메일은_더_나가지_않는다() {
        active("a@example.com");
        active("b@example.com");
        active("c@example.com");
        DailyRun run = preparedRun(false);
        mail.beforeSend(to -> {
            if (to.equals("b@example.com")) {
                throw quotaExceeded(SendQuota.DAILY);
            }
        });
        failDeliveryUpdatesUnless("failure_reason is null");
        pauser.onPause(d -> {
            if (saveRetries() == 1) {
                assertThat(statusByEmail(run))
                        .containsEntry("b@example.com", DeliveryStatus.SENDING)
                        .containsEntry("c@example.com", DeliveryStatus.PENDING);
                restoreDeliveryUpdates();
            }
        });

        sendStep.run(run.getId());

        assertThat(saveRetries()).isEqualTo(1);
        assertThat(mail.attempts()).containsExactly("a@example.com", "b@example.com");
        assertThat(reasonByEmail(run))
                .isEqualTo(Map.of(
                        "b@example.com", SendQuota.DAILY.failureReason(),
                        "c@example.com", SendQuota.DAILY.failureReason()));
    }

    @Test
    void 한도를_넘어도_중단된_전날에_남은_대기_행은_바꾸지_않는다() {
        Subscriber a = active("a@example.com");
        DailyRun yesterday = runs.save(new DailyRun(TODAY.minusDays(1), DailyRunStatus.SENT, NOW));
        deliveries.save(Delivery.forSubscriber(yesterday, a, NOW));
        DailyRun run = preparedRun(false);
        mail.beforeSend(to -> {
            throw quotaExceeded(SendQuota.DAILY);
        });

        sendStep.run(run.getId());

        assertThat(statusByEmail(yesterday)).isEqualTo(Map.of("a@example.com", DeliveryStatus.PENDING));
        assertThat(statusByEmail(run)).isEqualTo(Map.of("a@example.com", DeliveryStatus.FAILED));
    }

    @Test
    void 한도를_넘은_다음_날은_모든_활성_구독자에게_보내고_앞날의_행은_그대로다() {
        active("a@example.com");
        active("b@example.com");
        DailyRun run = preparedRun(false);
        DailyRun next = new DailyRun(TODAY.plusDays(1), DailyRunStatus.READY, NOW);
        next.setPreview(false);
        runs.save(next);
        mail.beforeSend(to -> {
            throw quotaExceeded(SendQuota.DAILY);
        });
        sendStep.run(run.getId());
        mail.reset();

        assertThat(sendStep.run(next.getId())).isEqualTo(new SendStep.Result(2, 0, 0));

        assertThat(mail.sent()).containsExactly("a@example.com", "b@example.com");
        assertThat(statusByEmail(run).values()).containsOnly(DeliveryStatus.FAILED);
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
