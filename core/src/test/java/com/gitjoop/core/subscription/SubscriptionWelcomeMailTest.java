package com.gitjoop.core.subscription;

import static org.assertj.core.api.Assertions.assertThat;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.gitjoop.core.CoreTestApplication;
import com.gitjoop.core.config.GitjoopProperties;
import com.gitjoop.core.ops.DailyOpsStats;
import com.gitjoop.core.port.MailDeliveryException;
import com.gitjoop.core.port.WelcomeMailPort;
import com.gitjoop.core.run.DailyRun;
import com.gitjoop.core.run.DailyRunRepository;
import com.gitjoop.core.run.DailyRunStatus;
import com.gitjoop.core.subscription.SubscriptionServiceTest.RecordingVerificationMail;
import com.gitjoop.core.testsupport.DatabaseCleaner;
import com.gitjoop.core.testsupport.MutableClock;
import com.gitjoop.core.testsupport.PostgresContainerConfiguration;
import com.gitjoop.core.testsupport.TestGitjoopProperties;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.core.task.TaskRejectedException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * BE-047 수용 기준 (F-042, DEC-32, 02-architecture.md §4.4 "환영 메일"): 인증 대기 구독자를 확정할 때만 환영 메일 포트를 1번 부르고, 같은
 * 트랜잭션에서 가장 최근 공개된 날을 {@code welcome_run_id}에 적는다. 포트·실행기가 실패해도 구독은 활성이고 로그에 주소가 없다.
 */
@SpringBootTest(
        classes = CoreTestApplication.class,
        properties = {
            TestGitjoopProperties.PUBLIC_BASE_URL,
            TestGitjoopProperties.OPERATOR_ADDRESS,
            TestGitjoopProperties.FROM_ADDRESS
        })
@Import({PostgresContainerConfiguration.class, SubscriptionServiceTest.Fakes.class})
class SubscriptionWelcomeMailTest {

    static final String EMAIL = "reader@example.com";

    @Autowired
    SubscriptionService service;

    @Autowired
    SubscriberRepository subscribers;

    @Autowired
    DailyRunRepository runs;

    @Autowired
    RecordingVerificationMail verificationMail;

    @Autowired
    RecordingWelcomeMail welcomeMail;

    @Autowired
    DailyOpsStats opsStats;

    @Autowired
    PlatformTransactionManager transactionManager;

    @Autowired
    GitjoopProperties properties;

    @Autowired
    MutableClock clock;

    @Autowired
    JdbcTemplate jdbc;

    Logger serviceLogger;
    ListAppender<ILoggingEvent> logs;

    @BeforeEach
    void reset() {
        new DatabaseCleaner(jdbc).clean();
        clock.set(SubscriptionServiceTest.START);
        verificationMail.sent.clear();
        verificationMail.fail = false;
        welcomeMail.reset();
        serviceLogger = (Logger) LoggerFactory.getLogger(SubscriptionService.class);
        logs = new ListAppender<>();
        logs.start();
        serviceLogger.addAppender(logs);
    }

    @AfterEach
    void tearDown() {
        serviceLogger.detachAppender(logs);
        new DatabaseCleaner(jdbc).clean();
    }

    private DailyRun run(LocalDate date, DailyRunStatus status) {
        return runs.saveAndFlush(new DailyRun(date, status, clock.instant()));
    }

    private String pendingToken(String email) {
        assertThat(service.subscribe(email, true).isAccepted()).isTrue();
        return verificationMail.last().token();
    }

    private Subscriber stored(String email) {
        return subscribers.findByEmail(email).orElseThrow();
    }

    private SubscriptionService serviceWith(WelcomeMailPort port, VerificationMailExecutor executor) {
        return new SubscriptionService(
                subscribers, verificationMail, port, runs, executor, opsStats, transactionManager, clock, properties);
    }

    private void assertLogsHaveNoEmail() {
        assertThat(logs.list)
                .allSatisfy(e -> assertThat(e.getFormattedMessage())
                        .doesNotContain(EMAIL)
                        .doesNotContain("@"));
    }

    @Test
    void 인증_대기_구독자를_확정하면_가장_최근_공개된_날로_환영_메일을_1번_보내고_welcome_run_id를_적는다() {
        run(LocalDate.of(2026, 11, 23), DailyRunStatus.SENT);
        DailyRun latest = run(LocalDate.of(2026, 11, 24), DailyRunStatus.SENT);
        run(LocalDate.of(2026, 11, 25), DailyRunStatus.READY);
        String token = pendingToken(EMAIL);

        assertThat(service.activate(token)).isEqualTo(ActivationResult.ACTIVATED);

        Subscriber s = stored(EMAIL);
        assertThat(s.getStatus()).isEqualTo(SubscriberStatus.ACTIVE);
        assertThat(s.getWelcomeRunId()).isEqualTo(latest.getId());
        assertThat(welcomeMail.sent).singleElement().satisfies(sent -> {
            assertThat(sent.email()).isEqualTo(EMAIL);
            assertThat(sent.unsubscribeToken()).isEqualTo(s.getUnsubscribeToken());
            assertThat(sent.digestDate()).isEqualTo(LocalDate.of(2026, 11, 24));
        });
    }

    @Test
    void 이미_활성인_구독자가_같은_토큰으로_다시_확정하면_메일이_가지_않고_welcome_run_id도_그대로다() {
        DailyRun first = run(LocalDate.of(2026, 11, 24), DailyRunStatus.SENT);
        String token = pendingToken(EMAIL);
        service.activate(token);
        run(LocalDate.of(2026, 11, 25), DailyRunStatus.SENT);

        assertThat(service.activate(token)).isEqualTo(ActivationResult.ACTIVATED);

        assertThat(welcomeMail.sent).hasSize(1);
        assertThat(stored(EMAIL).getWelcomeRunId()).isEqualTo(first.getId());
    }

    @Test
    void 공개된_날이_없으면_날짜_없이_보내고_welcome_run_id는_null이다() {
        run(LocalDate.of(2026, 11, 25), DailyRunStatus.SENDING);
        String token = pendingToken(EMAIL);

        service.activate(token);

        assertThat(stored(EMAIL).getWelcomeRunId()).isNull();
        assertThat(welcomeMail.sent)
                .singleElement()
                .satisfies(sent -> assertThat(sent.digestDate()).isNull());
    }

    @Test
    void 유효하지_않은_토큰이면_환영_메일이_가지_않는다() {
        pendingToken(EMAIL);

        assertThat(service.activate("wrong-token")).isEqualTo(ActivationResult.INVALID);

        assertThat(welcomeMail.sent).isEmpty();
        assertThat(stored(EMAIL).getWelcomeRunId()).isNull();
    }

    @Test
    void 포트가_예외를_던져도_구독은_활성이고_다시_보내지_않으며_로그에_주소가_없다() {
        DailyRun latest = run(LocalDate.of(2026, 11, 24), DailyRunStatus.SENT);
        String token = pendingToken(EMAIL);
        welcomeMail.failure = new MailDeliveryException("보내지 못함: " + EMAIL);

        assertThat(service.activate(token)).isEqualTo(ActivationResult.ACTIVATED);
        welcomeMail.failure = null;
        service.activate(token);

        Subscriber s = stored(EMAIL);
        assertThat(s.getStatus()).isEqualTo(SubscriberStatus.ACTIVE);
        assertThat(s.getWelcomeRunId()).isEqualTo(latest.getId());
        assertThat(welcomeMail.sent).isEmpty();
        assertThat(logs.list)
                .anySatisfy(e -> assertThat(e.getFormattedMessage())
                        .contains("환영 메일 발송 실패")
                        .contains("subscriberId=" + s.getId())
                        .contains(MailDeliveryException.class.getSimpleName()));
        assertLogsHaveNoEmail();
    }

    @Test
    void 포트가_예상_밖_런타임_예외를_던져도_구독은_활성이다() {
        String token = pendingToken(EMAIL);
        WelcomeMailPort broken = (email, unsubscribeToken, digestDate) -> {
            throw new IllegalStateException("템플릿 오류 " + email);
        };

        assertThat(serviceWith(broken, VerificationMailExecutor.sync()).activate(token))
                .isEqualTo(ActivationResult.ACTIVATED);

        assertThat(stored(EMAIL).getStatus()).isEqualTo(SubscriberStatus.ACTIVE);
        assertLogsHaveNoEmail();
    }

    @Test
    void 실행기가_작업을_받지_않아도_구독은_활성이고_로그에_주소가_없다() {
        String token = pendingToken(EMAIL);
        VerificationMailExecutor rejecting = new VerificationMailExecutor(task -> {
            throw new TaskRejectedException("닫힘 " + EMAIL);
        });

        assertThat(serviceWith(welcomeMail, rejecting).activate(token)).isEqualTo(ActivationResult.ACTIVATED);

        Subscriber s = stored(EMAIL);
        assertThat(s.getStatus()).isEqualTo(SubscriberStatus.ACTIVE);
        assertThat(welcomeMail.sent).isEmpty();
        assertThat(logs.list)
                .anySatisfy(e -> assertThat(e.getFormattedMessage())
                        .contains("환영 메일 발송 작업을 맡기지 못함")
                        .contains("subscriberId=" + s.getId()));
        assertLogsHaveNoEmail();
    }

    @Test
    void 포트는_활성화가_커밋된_뒤에_불린다() {
        DailyRun latest = run(LocalDate.of(2026, 11, 24), DailyRunStatus.SENT);
        String token = pendingToken(EMAIL);
        List<String> seen = new ArrayList<>();
        WelcomeMailPort checking = (email, unsubscribeToken, digestDate) -> seen.add(jdbc.queryForObject(
                "select status || ':' || welcome_run_id from subscriber where email = ?", String.class, email));

        serviceWith(checking, VerificationMailExecutor.sync()).activate(token);

        assertThat(seen).containsExactly("ACTIVE:" + latest.getId());
    }

    @Test
    void 바깥_트랜잭션_안에서_확정하면_바깥이_커밋된_뒤에_보내고_되돌리면_보내지_않는다() {
        String token = pendingToken(EMAIL);
        TransactionTemplate outer = new TransactionTemplate(transactionManager);

        outer.executeWithoutResult(status -> {
            service.activate(token);
            status.setRollbackOnly();
        });
        assertThat(welcomeMail.sent).isEmpty();
        assertThat(stored(EMAIL).getStatus()).isEqualTo(SubscriberStatus.PENDING);

        outer.executeWithoutResult(status -> {
            service.activate(token);
            assertThat(welcomeMail.sent).isEmpty();
        });
        assertThat(welcomeMail.sent).hasSize(1);
    }

    @Test
    void 같은_토큰으로_동시에_두_번_확정해도_환영_메일은_1통이다() throws Exception {
        run(LocalDate.of(2026, 11, 24), DailyRunStatus.SENT);
        String token = pendingToken(EMAIL);
        int threads = 4;
        CyclicBarrier start = new CyclicBarrier(threads);
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        List<Future<ActivationResult>> results = new CopyOnWriteArrayList<>();
        try {
            for (int i = 0; i < threads; i++) {
                results.add(pool.submit(() -> {
                    start.await(10, TimeUnit.SECONDS);
                    return service.activate(token);
                }));
            }
            for (Future<ActivationResult> result : results) {
                assertThat(result.get(30, TimeUnit.SECONDS)).isEqualTo(ActivationResult.ACTIVATED);
            }
        } finally {
            pool.shutdownNow();
        }

        assertThat(welcomeMail.sent).hasSize(1);
    }

    @Test
    void 수신_거부_뒤_다시_구독해_확정하면_새_구독자로_환영_메일을_다시_보낸다() {
        String first = pendingToken(EMAIL);
        service.activate(first);
        service.unsubscribe(stored(EMAIL).getUnsubscribeToken());

        service.activate(pendingToken(EMAIL));

        assertThat(welcomeMail.sent).hasSize(2);
        assertThat(welcomeMail.sent.get(0).unsubscribeToken())
                .isNotEqualTo(welcomeMail.sent.get(1).unsubscribeToken());
    }
}
