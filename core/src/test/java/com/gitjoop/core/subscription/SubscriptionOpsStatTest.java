package com.gitjoop.core.subscription;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.gitjoop.core.CoreTestApplication;
import com.gitjoop.core.config.GitjoopProperties;
import com.gitjoop.core.ops.DailyOpsStat;
import com.gitjoop.core.ops.DailyOpsStatRepository;
import com.gitjoop.core.ops.DailyOpsStats;
import com.gitjoop.core.run.DailyRunRepository;
import com.gitjoop.core.subscription.SubscriptionServiceTest.RecordingVerificationMail;
import com.gitjoop.core.testsupport.DatabaseCleaner;
import com.gitjoop.core.testsupport.MutableClock;
import com.gitjoop.core.testsupport.PostgresContainerConfiguration;
import com.gitjoop.core.testsupport.TestGitjoopProperties;
import java.sql.Connection;
import java.sql.Statement;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import javax.sql.DataSource;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.CannotCreateTransactionException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/** BE-149 (F-061, 02-architecture.md §4.8): 구독 인증과 수신 거부가 하루 운영 숫자를 세고, 세지 못해도 결과가 전과 같다. */
@SpringBootTest(
        classes = CoreTestApplication.class,
        properties = {
            TestGitjoopProperties.PUBLIC_BASE_URL,
            TestGitjoopProperties.OPERATOR_ADDRESS,
            TestGitjoopProperties.FROM_ADDRESS
        })
@Import({PostgresContainerConfiguration.class, SubscriptionServiceTest.Fakes.class})
@ExtendWith(OutputCaptureExtension.class)
class SubscriptionOpsStatTest {

    static final LocalDate DAY = LocalDate.of(2026, 12, 10);
    static final String EMAIL = "reader@example.com";

    @Autowired
    SubscriptionService service;

    @Autowired
    SubscriberRepository subscribers;

    @Autowired
    DailyOpsStatRepository stats;

    @Autowired
    DailyOpsStats opsStats;

    @Autowired
    RecordingVerificationMail mail;

    @Autowired
    DailyRunRepository runs;

    @Autowired
    PlatformTransactionManager transactionManager;

    @Autowired
    GitjoopProperties properties;

    @Autowired
    MutableClock clock;

    @Autowired
    DataSource dataSource;

    @Autowired
    JdbcTemplate jdbc;

    @BeforeEach
    void setUp() {
        new DatabaseCleaner(jdbc).clean();
        clock.set(DAY, LocalTime.of(9, 0));
        mail.sent.clear();
        mail.fail = false;
    }

    @AfterEach
    void restore() {
        jdbc.execute("alter table daily_ops_stat drop constraint if exists test_ops_stat_fails");
    }

    private String pendingToken(String email) {
        service.subscribe(email, true);
        return mail.last().token();
    }

    private String activate(String email) {
        assertThat(service.activate(pendingToken(email))).isEqualTo(ActivationResult.ACTIVATED);
        return unsubscribeToken(email);
    }

    private String unsubscribeToken(String email) {
        return subscribers.findByEmail(email).orElseThrow().getUnsubscribeToken();
    }

    private void assertStat(LocalDate date, int active, int joined, int left) {
        DailyOpsStat stat = stats.findById(date).orElseThrow();
        assertThat(List.of(stat.getActiveSubscribers(), stat.getNewSubscribers(), stat.getLeftSubscribers()))
                .as("%s 활성·새 구독·해지", date)
                .containsExactly(active, joined, left);
    }

    @Test
    void 인증을_마치면_새_구독이_1_늘고_이미_활성인_링크를_다시_확정하면_늘지_않는다() {
        String token = pendingToken(EMAIL);
        assertThat(stats.count()).as("신청만으로는 세지 않음").isZero();

        assertThat(service.activate(token)).isEqualTo(ActivationResult.ACTIVATED);
        assertStat(DAY, 1, 1, 0);

        assertThat(service.activate(token)).isEqualTo(ActivationResult.ACTIVATED);
        assertThat(service.activate("unknown")).isEqualTo(ActivationResult.INVALID);
        assertStat(DAY, 1, 1, 0);
    }

    @Test
    void 활성_구독자가_수신_거부하면_해지가_1이고_같은_요청이_다시_와도_1이다() {
        String token = activate(EMAIL);
        activate("other@example.com");

        service.unsubscribe(token);
        service.unsubscribe(token);

        assertStat(DAY, 1, 2, 1);
    }

    @Test
    void 인증_대기_행이_수신_거부나_만료로_지워지면_해지가_늘지_않는다() {
        opsStats.refreshToday();
        pendingToken(EMAIL);
        service.unsubscribe(unsubscribeToken(EMAIL));
        assertThat(subscribers.count()).isZero();

        pendingToken("expired@example.com");
        clock.advance(properties.subscription().verificationTtl().plusSeconds(1));
        opsStats.refreshToday();
        assertThat(service.deleteExpiredPending()).isEqualTo(1);

        assertStat(DAY, 0, 0, 0);
        assertStat(DAY.plusDays(1), 0, 0, 0);
    }

    @Test
    void 자정_앞뒤의_구독과_해지가_각각_그날에_들어가고_전날_행은_바뀌지_않는다() {
        clock.set(DAY, LocalTime.of(23, 59, 59));
        String first = activate("first@example.com");
        String second = activate("second@example.com");
        service.unsubscribe(first);
        assertStat(DAY, 1, 2, 1);

        clock.set(DAY.plusDays(1), LocalTime.MIDNIGHT);
        activate("third@example.com");
        service.unsubscribe(second);
        activate("fourth@example.com");

        assertStat(DAY.plusDays(1), 2, 2, 1);
        assertStat(DAY, 1, 2, 1);
    }

    @Test
    @Timeout(60)
    void 연결_풀보다_많은_사람이_동시에_인증하고_해지해도_멈추지_않고_세_숫자가_맞다() throws Exception {
        int people = 6 * PostgresContainerConfiguration.MAXIMUM_POOL_SIZE;
        List<String> leaving = new ArrayList<>();
        List<String> joining = new ArrayList<>();
        for (int i = 0; i < people; i++) {
            leaving.add(activate("leaving" + i + "@example.com"));
            joining.add(pendingToken("joining" + i + "@example.com"));
        }
        assertStat(DAY, people, people, 0);

        CountDownLatch go = new CountDownLatch(1);
        List<Future<?>> done = new ArrayList<>();
        long started;
        try (ExecutorService threads = Executors.newVirtualThreadPerTaskExecutor()) {
            for (int i = 0; i < people; i++) {
                String leavingToken = leaving.get(i);
                String joiningToken = joining.get(i);
                done.add(threads.submit(() -> {
                    go.await();
                    service.unsubscribe(leavingToken);
                    return null;
                }));
                done.add(threads.submit(() -> {
                    go.await();
                    assertThat(service.activate(joiningToken)).isEqualTo(ActivationResult.ACTIVATED);
                    return null;
                }));
            }
            started = System.nanoTime();
            go.countDown();
            for (Future<?> f : done) {
                f.get(40, TimeUnit.SECONDS);
            }
        }
        assertThat(Duration.ofNanos(System.nanoTime() - started))
                .as("연결을 기다리다 시간 초과(30초)에 걸리지 않음")
                .isLessThan(Duration.ofSeconds(15));
        assertThat(subscribers.count()).isEqualTo(people);
        assertStat(DAY, people, 2 * people, people);
    }

    @Test
    void 본래_트랜잭션이_되돌려지면_세지_않는다() {
        String token = pendingToken(EMAIL);
        String active = activate("active@example.com");

        new TransactionTemplate(transactionManager).executeWithoutResult(status -> {
            service.activate(token);
            service.unsubscribe(active);
            status.setRollbackOnly();
        });

        assertThat(subscribers.findByEmail(EMAIL).orElseThrow().getStatus()).isEqualTo(SubscriberStatus.PENDING);
        assertThat(subscribers.findByEmail("active@example.com")).isPresent();
        assertStat(DAY, 1, 1, 0);
    }

    @Test
    void 제약에_걸려_숫자를_쓰지_못해도_구독과_수신_거부는_되고_로그에_개인정보가_없다(CapturedOutput output) {
        String token = pendingToken(EMAIL);
        jdbc.execute("alter table daily_ops_stat add constraint test_ops_stat_fails check (stat_date is null)");

        assertThat(service.activate(token)).isEqualTo(ActivationResult.ACTIVATED);
        Subscriber stored = subscribers.findByEmail(EMAIL).orElseThrow();
        assertThat(stored.getStatus()).isEqualTo(SubscriberStatus.ACTIVE);
        service.unsubscribe(stored.getUnsubscribeToken());

        assertThat(subscribers.count()).isZero();
        assertThat(stats.count()).isZero();
        assertOpsLogs(output, 2, "DataIntegrityViolationException");
        assertThat(output.getAll()).doesNotContain(EMAIL).doesNotContain(stored.getUnsubscribeToken());
    }

    @Test
    void DB에_연결하지_못해_숫자를_쓰지_못해도_구독과_수신_거부는_된다(CapturedOutput output) {
        PlatformTransactionManager down = mock(PlatformTransactionManager.class);
        when(down.getTransaction(any())).thenThrow(new CannotCreateTransactionException("down " + EMAIL));
        SubscriptionService withoutStats = new SubscriptionService(
                subscribers,
                mail,
                new RecordingWelcomeMail(),
                runs,
                VerificationMailExecutor.sync(),
                new DailyOpsStats(stats, down, clock),
                transactionManager,
                clock,
                properties);

        assertThat(withoutStats.activate(pendingToken(EMAIL))).isEqualTo(ActivationResult.ACTIVATED);
        withoutStats.unsubscribe(unsubscribeToken(EMAIL));

        assertThat(subscribers.count()).isZero();
        assertOpsLogs(output, 2, "CannotCreateTransactionException");
        assertThat(output.getAll()).doesNotContain(EMAIL);
    }

    @Test
    void 숫자_행이_다른_곳에서_잠겨_있어도_정한_시간_안에_구독이_끝나고_풀리면_다시_센다(CapturedOutput output) throws Exception {
        opsStats.refreshToday();
        String token = pendingToken(EMAIL);
        try (Connection other = dataSource.getConnection();
                Statement lock = other.createStatement()) {
            other.setAutoCommit(false);
            lock.execute("select * from daily_ops_stat for update");
            long started = System.nanoTime();

            assertThat(service.activate(token)).isEqualTo(ActivationResult.ACTIVATED);

            assertThat(Duration.ofNanos(System.nanoTime() - started)).isLessThan(Duration.ofSeconds(10));
            other.rollback();
        }
        assertThat(subscribers.findByEmail(EMAIL).orElseThrow().getStatus()).isEqualTo(SubscriberStatus.ACTIVE);
        assertOpsLogs(output, 1, "Exception");
        assertStat(DAY, 0, 0, 0);

        activate("next@example.com");
        assertStat(DAY, 2, 1, 0);
    }

    private static void assertOpsLogs(CapturedOutput output, int count, String exceptionName) {
        assertThat(output.getAll().lines().filter(line -> line.contains("하루 운영 숫자를 적지 못함")))
                .hasSize(count)
                .allSatisfy(line -> assertThat(line).contains("WARN").contains(exceptionName));
    }
}
