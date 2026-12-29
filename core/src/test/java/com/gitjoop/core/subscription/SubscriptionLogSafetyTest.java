package com.gitjoop.core.subscription;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.AdditionalAnswers.delegatesTo;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.gitjoop.core.CoreTestApplication;
import com.gitjoop.core.config.GitjoopProperties;
import com.gitjoop.core.ops.DailyOpsStats;
import com.gitjoop.core.port.VerificationMailPort;
import com.gitjoop.core.run.DailyRunRepository;
import com.gitjoop.core.testsupport.DatabaseCleaner;
import com.gitjoop.core.testsupport.MutableClock;
import com.gitjoop.core.testsupport.PostgresContainerConfiguration;
import com.gitjoop.core.testsupport.TestGitjoopProperties;
import java.time.Duration;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * BE-021 수용 기준: 동시 신청·재시도 실패·{@code REQUIRES_NEW}·수신 거부와 정리 로그 (02-architecture.md §4.3·§4.4).
 *
 * <p>경합을 정해진 순서로 만들기 위해, 실제 리포지토리에 위임하는 목으로 {@code findForUpdateByEmail}만 바꾼
 * 서비스를 직접 만든다. 나머지(트랜잭션 관리자, 설정, Clock)는 실제 빈이다.
 */
@SpringBootTest(
        classes = CoreTestApplication.class,
        properties = {
            TestGitjoopProperties.PUBLIC_BASE_URL,
            TestGitjoopProperties.OPERATOR_ADDRESS,
            TestGitjoopProperties.FROM_ADDRESS
        })
@Import({PostgresContainerConfiguration.class, SubscriptionServiceTest.Fakes.class})
class SubscriptionLogSafetyTest {

    static final String EMAIL = "someone@example.com";

    /** 여러 스레드에서 불려도 되는 기록용 인증 메일 포트. */
    static class ConcurrentRecordingMail implements VerificationMailPort {
        final List<String> sentTo = new CopyOnWriteArrayList<>();

        @Override
        public void sendVerificationMail(String email, String verifyUrl) {
            sentTo.add(email);
        }
    }

    @Autowired
    SubscriptionService service;

    @Autowired
    SubscriberRepository subscribers;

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

    @Autowired
    DailyRunRepository runs;

    final ConcurrentRecordingMail mail = new ConcurrentRecordingMail();
    ListAppender<ILoggingEvent> logs;
    Logger serviceLogger;

    @BeforeEach
    void setUp() {
        new DatabaseCleaner(jdbc).clean();
        clock.set(SubscriptionServiceTest.START);
        serviceLogger = (Logger) LoggerFactory.getLogger(SubscriptionService.class);
        logs = new ListAppender<>();
        logs.start();
        serviceLogger.addAppender(logs);
    }

    @AfterEach
    void tearDown() {
        serviceLogger.detachAppender(logs);
    }

    private SubscriberRepository delegatingRepository() {
        return mock(SubscriberRepository.class, delegatesTo(subscribers));
    }

    private SubscriptionService serviceWith(SubscriberRepository repository) {
        return new SubscriptionService(
                repository,
                mail,
                new RecordingWelcomeMail(),
                runs,
                VerificationMailExecutor.sync(),
                opsStats,
                transactionManager,
                clock,
                properties);
    }

    private long rowCount() {
        return jdbc.queryForObject("select count(*) from subscriber where email = ?", Long.class, EMAIL);
    }

    private int mailCountToday() {
        Subscriber stored = subscribers.findByEmail(EMAIL).orElseThrow();
        LocalDate today = LocalDate.of(2026, 11, 25);
        return today.equals(stored.getVerificationMailDate()) ? stored.getVerificationMailCount() : 0;
    }

    private List<ILoggingEvent> events() {
        return logs.list;
    }

    private void assertNoEmailInLogs() {
        assertThat(events()).allSatisfy(event -> {
            assertThat(event.getFormattedMessage()).doesNotContain(EMAIL).doesNotContain("Key (email)");
            assertThat(event.getThrowableProxy()).as("예외 스택은 남기지 않음").isNull();
        });
    }

    // ── 같은 새 주소 동시 신청 ─────────────────────────────────────────

    @Test
    void 같은_새_주소로_동시에_2번_신청하면_행은_1개이고_둘_다_받아들임이며_인증_메일은_3통_이하() throws Exception {
        SubscriberRepository repository = delegatingRepository();
        CyclicBarrier bothLookedUp = new CyclicBarrier(2);
        AtomicInteger lookups = new AtomicInteger();
        // 두 신청이 모두 "행 없음"을 본 뒤에야 넣도록 맞춘다. 그러면 한쪽은 반드시 유일 제약에 걸린다.
        doAnswer(invocation -> {
                    Optional<Subscriber> found = subscribers.findForUpdateByEmail(invocation.getArgument(0));
                    if (lookups.incrementAndGet() <= 2) {
                        bothLookedUp.await(10, TimeUnit.SECONDS);
                    }
                    return found;
                })
                .when(repository)
                .findForUpdateByEmail(anyString());
        SubscriptionService concurrent = serviceWith(repository);

        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            Future<SubscribeResult> first = pool.submit(() -> concurrent.subscribe(EMAIL, true));
            Future<SubscribeResult> second = pool.submit(() -> concurrent.subscribe(EMAIL, true));

            assertThat(first.get(30, TimeUnit.SECONDS).isAccepted()).isTrue();
            assertThat(second.get(30, TimeUnit.SECONDS).isAccepted()).isTrue();
        } finally {
            pool.shutdownNow();
        }

        assertThat(lookups.get()).as("한쪽은 유일 제약에 걸려 다시 찾음").isEqualTo(3);
        assertThat(rowCount()).isEqualTo(1);
        assertThat(mailCountToday()).isBetween(1, 3);
        assertThat(mail.sentTo).hasSizeBetween(1, 3).containsOnly(EMAIL);
        assertNoEmailInLogs();
    }

    // ── 재시도도 유일 제약에 걸림 ──────────────────────────────────────

    @Test
    void 재시도까지_유일_제약에_걸리면_예외_없이_받아들임이고_로그에는_클래스_이름_사슬만() {
        assertThat(service.subscribe(EMAIL, true).isAccepted()).isTrue();
        int mailsBefore = mailCountToday();
        logs.list.clear();

        SubscriberRepository repository = delegatingRepository();
        // 행이 있는데도 늘 "없음"을 보게 해서 두 번 모두 새 행을 넣다가 유일 제약에 걸리게 한다.
        doReturn(Optional.empty()).when(repository).findForUpdateByEmail(anyString());

        SubscribeResult result = serviceWith(repository).subscribe(EMAIL, true);

        assertThat(result.isAccepted()).isTrue();
        assertThat(mail.sentTo).isEmpty();
        assertThat(rowCount()).isEqualTo(1);
        assertThat(mailCountToday()).isEqualTo(mailsBefore);
        assertThat(events()).anySatisfy(event -> {
            assertThat(event.getLevel()).isEqualTo(Level.WARN);
            assertThat(event.getFormattedMessage()).contains("DataIntegrityViolationException ← ");
        });
        assertNoEmailInLogs();
    }

    // ── 바깥 트랜잭션 안에서 신청 (REQUIRES_NEW) ───────────────────────

    @Test
    void 바깥_트랜잭션_안에서_불러도_동시_신청_재시도가_동작한다() {
        assertThat(service.subscribe(EMAIL, true).isAccepted()).isTrue();

        SubscriberRepository repository = delegatingRepository();
        // 첫 조회만 "없음"(상대가 막 넣은 상황) → 유일 제약 → 재시도에서 실제 행을 찾는다.
        doReturn(Optional.empty())
                .doAnswer(invocation -> subscribers.findForUpdateByEmail(invocation.getArgument(0)))
                .when(repository)
                .findForUpdateByEmail(anyString());
        SubscriptionService inner = serviceWith(repository);

        SubscribeResult result =
                new TransactionTemplate(transactionManager).execute(status -> inner.subscribe(EMAIL, true));

        assertThat(result.isAccepted()).isTrue();
        assertThat(rowCount()).isEqualTo(1);
        assertThat(mailCountToday()).as("재시도에서 새 토큰을 발급함").isEqualTo(2);
        assertThat(mail.sentTo).as("바깥 트랜잭션 커밋 뒤 발송").containsExactly(EMAIL);
    }

    // ── 수신 거부·정리 로그 ───────────────────────────────────────────

    @Test
    void 수신_거부_로그에_구독자_ID가_있고_이메일은_없다() {
        assertThat(service.subscribe(EMAIL, true).isAccepted()).isTrue();
        Subscriber stored = subscribers.findByEmail(EMAIL).orElseThrow();
        logs.list.clear();

        service.unsubscribe(stored.getUnsubscribeToken());

        assertThat(rowCount()).isZero();
        assertThat(events()).anySatisfy(event -> {
            assertThat(event.getLevel()).isEqualTo(Level.INFO);
            assertThat(event.getFormattedMessage()).contains("subscriberId=" + stored.getId());
        });
        assertThat(events())
                .allSatisfy(
                        event -> assertThat(event.getFormattedMessage()).doesNotContain(stored.getUnsubscribeToken()));
        assertNoEmailInLogs();
    }

    @Test
    void 모르는_토큰으로_수신_거부하면_로그를_남기지_않는다() {
        service.unsubscribe("unknown-token");

        assertThat(events()).isEmpty();
    }

    @Test
    void 미인증_정리가_0건이면_info_로그를_남기지_않는다() {
        Level before = serviceLogger.getLevel();
        serviceLogger.setLevel(Level.DEBUG);
        try {
            assertThat(service.deleteExpiredPending()).isZero();
        } finally {
            serviceLogger.setLevel(before);
        }

        assertThat(events()).noneMatch(event -> event.getLevel().isGreaterOrEqual(Level.INFO));
        assertThat(events()).anyMatch(event -> event.getLevel() == Level.DEBUG);
    }

    @Test
    void 미인증_정리가_있으면_info_로그로_건수를_남긴다() {
        assertThat(service.subscribe(EMAIL, true).isAccepted()).isTrue();
        clock.advance(Duration.ofHours(25));

        assertThat(service.deleteExpiredPending()).isEqualTo(1);

        assertThat(events()).anySatisfy(event -> {
            assertThat(event.getLevel()).isEqualTo(Level.INFO);
            assertThat(event.getFormattedMessage()).contains("1건");
        });
    }
}
