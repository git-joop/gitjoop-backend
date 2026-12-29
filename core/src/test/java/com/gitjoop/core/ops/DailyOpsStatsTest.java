package com.gitjoop.core.ops;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.gitjoop.core.CoreTestApplication;
import com.gitjoop.core.port.VerificationMailPort;
import com.gitjoop.core.port.WelcomeMailPort;
import com.gitjoop.core.subscription.Subscriber;
import com.gitjoop.core.subscription.SubscriberRepository;
import com.gitjoop.core.subscription.SubscriberStatus;
import com.gitjoop.core.testsupport.DatabaseCleaner;
import com.gitjoop.core.testsupport.MutableClock;
import com.gitjoop.core.testsupport.PostgresContainerConfiguration;
import com.gitjoop.core.testsupport.TestGitjoopProperties;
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
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/** BE-149 (F-061, 02-architecture.md §4.8): 하루 운영 숫자 표와 {@link DailyOpsStats}의 규칙을 실제 DB로 확인한다. */
@SpringBootTest(
        classes = CoreTestApplication.class,
        properties = {
            TestGitjoopProperties.PUBLIC_BASE_URL,
            TestGitjoopProperties.OPERATOR_ADDRESS,
            TestGitjoopProperties.FROM_ADDRESS,
            "spring.jpa.hibernate.ddl-auto=validate"
        })
@Import({PostgresContainerConfiguration.class, DailyOpsStatsTest.Fakes.class})
@ExtendWith(OutputCaptureExtension.class)
class DailyOpsStatsTest {

    static final LocalDate TODAY = LocalDate.of(2026, 12, 10);
    static final LocalDate YESTERDAY = TODAY.minusDays(1);

    @TestConfiguration(proxyBeanMethods = false)
    static class Fakes {
        @Bean
        @Primary
        MutableClock testClock() {
            return new MutableClock();
        }

        @Bean
        VerificationMailPort verificationMail() {
            return (email, url) -> {};
        }

        @Bean
        WelcomeMailPort welcomeMail() {
            return (email, token, date) -> {};
        }
    }

    @Autowired
    DailyOpsStats opsStats;

    @Autowired
    DailyOpsStatRepository stats;

    @Autowired
    SubscriberRepository subscribers;

    @Autowired
    PlatformTransactionManager transactionManager;

    @Autowired
    MutableClock clock;

    @Autowired
    JdbcTemplate jdbc;

    @BeforeEach
    void setUp() {
        new DatabaseCleaner(jdbc).clean();
        clock.set(TODAY, LocalTime.of(9, 0));
    }

    private void active(String name) {
        Subscriber s = new Subscriber(name + "@example.com", "unsub-" + name, clock.instant());
        s.setStatus(SubscriberStatus.ACTIVE);
        subscribers.save(s);
    }

    private @Nullable Integer emptySearches(LocalDate date) {
        return stats.findById(date).orElseThrow().getEmptySearches();
    }

    private void assertStat(LocalDate date, int active, int joined, int left, int failures) {
        DailyOpsStat stat = stats.findById(date).orElseThrow();
        assertThat(stat.getStatDate()).isEqualTo(date);
        assertThat(stat.getActiveSubscribers()).as("활성").isEqualTo(active);
        assertThat(stat.getNewSubscribers()).as("새 구독").isEqualTo(joined);
        assertThat(stat.getLeftSubscribers()).as("해지").isEqualTo(left);
        assertThat(stat.getSendFailures()).as("발송 실패").isEqualTo(failures);
        assertThat(stat.getEmptySearches()).as("결과 없는 검색").isZero();
    }

    @Test
    void 표에는_날짜와_숫자_칸만_있다() {
        assertThat(jdbc.queryForList(
                        "select column_name || ' ' || data_type || ' ' || is_nullable from information_schema.columns"
                                + " where table_name = 'daily_ops_stat' order by ordinal_position",
                        String.class))
                .containsExactly(
                        "stat_date date NO",
                        "active_subscribers integer YES",
                        "new_subscribers integer YES",
                        "left_subscribers integer YES",
                        "send_failures integer YES",
                        "empty_searches integer YES");
    }

    @Test
    void 아무_일이_없는_날에도_오늘_행을_0으로_만들고_결과_없는_검색도_0이다() {
        opsStats.refreshToday();

        assertStat(TODAY, 0, 0, 0, 0);
    }

    @Test
    void 다시_쓰면_활성_구독자_수만_바로잡고_센_숫자는_그대로다() {
        opsStats.subscriberActivated(clock.instant());
        opsStats.activeSubscriberDeleted(clock.instant());
        opsStats.sendFinished(TODAY, 3);
        active("a");
        active("b");
        subscribers.save(new Subscriber("pending@example.com", "unsub-pending", clock.instant()));

        opsStats.refreshToday();

        assertStat(TODAY, 2, 1, 1, 3);
    }

    @Test
    void 날이_바뀌면_새_행을_만들고_전날_행은_바뀌지_않는다() {
        active("a");
        opsStats.refreshToday();
        clock.set(TODAY.plusDays(1), LocalTime.MIDNIGHT);
        active("b");

        opsStats.refreshToday();

        assertStat(TODAY, 1, 0, 0, 0);
        assertStat(TODAY.plusDays(1), 2, 0, 0, 0);
    }

    @Test
    void 자정_직전에_처리한_일을_자정_뒤에_세면_처리한_날에_들어간다() {
        opsStats.refreshToday();
        var processedAt = clock.instant();
        clock.set(TODAY.plusDays(1), LocalTime.MIDNIGHT);
        active("a");

        opsStats.subscriberActivated(processedAt);

        assertStat(TODAY, 1, 1, 0, 0);
        assertThat(stats.count()).isEqualTo(1);
    }

    @Test
    void 지난_날짜는_행이_있을_때만_고치고_새로_만들지_않는다() {
        var yesterday = clock.instant().minus(Duration.ofDays(1));

        opsStats.sendFinished(YESTERDAY, 4);
        opsStats.subscriberActivated(yesterday);
        opsStats.activeSubscriberDeleted(yesterday);
        assertThat(stats.count()).isZero();

        jdbc.update("insert into daily_ops_stat (stat_date, send_failures) values (?, 0)", YESTERDAY);
        opsStats.sendFinished(YESTERDAY, 4);
        assertThat(stats.findById(YESTERDAY).orElseThrow().getSendFailures()).isEqualTo(4);
        assertThat(stats.count()).isEqualTo(1);
    }

    @Test
    void 바깥_트랜잭션이_되돌려지면_세지_않고_커밋되면_센다() {
        TransactionTemplate outer = new TransactionTemplate(transactionManager);

        outer.executeWithoutResult(status -> {
            opsStats.subscriberActivated(clock.instant());
            status.setRollbackOnly();
        });
        assertThat(stats.count()).isZero();

        outer.executeWithoutResult(status -> {
            opsStats.subscriberActivated(clock.instant());
            assertThat(jdbc.queryForObject("select count(*) from daily_ops_stat", Integer.class))
                    .isZero();
        });
        assertStat(TODAY, 0, 1, 0, 0);
    }

    @Test
    void 결과_없는_검색은_한_번에_1씩_늘고_다른_숫자는_그대로이며_처음_세면_오늘_행을_만든다() {
        active("a");
        opsStats.emptySearchFound();
        assertThat(stats.findById(TODAY).orElseThrow())
                .extracting(
                        DailyOpsStat::getActiveSubscribers,
                        DailyOpsStat::getNewSubscribers,
                        DailyOpsStat::getLeftSubscribers,
                        DailyOpsStat::getSendFailures,
                        DailyOpsStat::getEmptySearches)
                .containsExactly(1, 0, 0, 0, 1);

        opsStats.subscriberActivated(clock.instant());
        opsStats.activeSubscriberDeleted(clock.instant());
        opsStats.sendFinished(TODAY, 3);
        opsStats.emptySearchFound();
        opsStats.refreshToday();

        assertThat(stats.findById(TODAY).orElseThrow())
                .extracting(
                        DailyOpsStat::getActiveSubscribers,
                        DailyOpsStat::getNewSubscribers,
                        DailyOpsStat::getLeftSubscribers,
                        DailyOpsStat::getSendFailures,
                        DailyOpsStat::getEmptySearches)
                .containsExactly(1, 1, 1, 3, 2);
    }

    @Test
    void 세기_전에_만든_null_행은_다시_써도_null이고_처음_셀_때_1이_된다() {
        jdbc.update("insert into daily_ops_stat (stat_date, send_failures) values (?, 0), (?, 0)", YESTERDAY, TODAY);
        opsStats.refreshToday();
        assertThat(emptySearches(TODAY)).isNull();

        opsStats.emptySearchFound();

        assertThat(emptySearches(TODAY)).isEqualTo(1);
        assertThat(emptySearches(YESTERDAY)).as("지난 날").isNull();
    }

    @Test
    void 결과_없는_검색은_KST_자정에_다음_날로_넘어간다() {
        clock.set(TODAY, LocalTime.of(23, 59, 59));
        opsStats.emptySearchFound();
        clock.set(TODAY.plusDays(1), LocalTime.MIDNIGHT);
        opsStats.emptySearchFound();
        opsStats.emptySearchFound();

        assertThat(emptySearches(TODAY)).isEqualTo(1);
        assertThat(emptySearches(TODAY.plusDays(1))).isEqualTo(2);
    }

    @Test
    void 결과_없는_검색을_동시에_세어도_빠지지_않는다() throws Exception {
        int times = 40;
        CountDownLatch go = new CountDownLatch(1);
        List<Future<?>> all = new ArrayList<>();
        try (ExecutorService threads = Executors.newFixedThreadPool(8)) {
            for (int i = 0; i < times; i++) {
                all.add(threads.submit(() -> {
                    go.await();
                    opsStats.emptySearchFound();
                    return null;
                }));
            }
            go.countDown();
            for (Future<?> one : all) {
                one.get(30, TimeUnit.SECONDS);
            }
        }

        assertThat(emptySearches(TODAY)).isEqualTo(times);
    }

    @Test
    void 결과_없는_검색을_적다가_예외가_나도_던지지_않고_클래스_이름만_남긴다(CapturedOutput output) {
        DailyOpsStatRepository broken = mock(DailyOpsStatRepository.class);
        when(broken.addEmptySearch(any())).thenThrow(new IllegalStateException("비밀 메시지"));

        new DailyOpsStats(broken, transactionManager, clock).emptySearchFound();

        verify(broken).addEmptySearch(TODAY);
        assertThat(output.getAll())
                .contains("하루 운영 숫자를 적지 못함(결과 없는 검색): IllegalStateException")
                .doesNotContain("비밀 메시지");
    }

    @Test
    void 오늘_행이_잠겨_있으면_결과_없는_검색은_정한_시간만_기다리고_돌아온다(CapturedOutput output) throws Exception {
        opsStats.refreshToday();
        new TransactionTemplate(transactionManager).executeWithoutResult(status -> {
            jdbc.queryForList("select 1 from daily_ops_stat for update");
            try (ExecutorService threads = Executors.newVirtualThreadPerTaskExecutor()) {
                assertThat(threads.submit(opsStats::emptySearchFound))
                        .succeedsWithin(DailyOpsStats.WRITE_TIMEOUT.plusSeconds(5));
            }
        });

        assertThat(emptySearches(TODAY)).isZero();
        assertThat(output.getAll()).contains("하루 운영 숫자를 적지 못함(결과 없는 검색)");
    }

    @Test
    void 앞선_기록이_멈춰_있으면_정한_시간만_기다리고_돌아오며_인터럽트되면_바로_돌아온다(CapturedOutput output) throws Exception {
        CountDownLatch started = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        DailyOpsStatRepository stuck = mock(DailyOpsStatRepository.class);
        doAnswer(inv -> {
                    started.countDown();
                    release.await();
                    return 1;
                })
                .when(stuck)
                .addToday(any(), anyInt(), anyInt());
        DailyOpsStats service = new DailyOpsStats(stuck, transactionManager, clock);
        try (ExecutorService threads = Executors.newVirtualThreadPerTaskExecutor()) {
            try {
                Future<?> first = threads.submit(service::refreshToday);
                assertThat(started.await(10, TimeUnit.SECONDS)).isTrue();

                Future<Boolean> interrupted = threads.submit(() -> {
                    Thread.currentThread().interrupt();
                    service.refreshToday();
                    return Thread.interrupted();
                });
                assertThat(interrupted.get(2, TimeUnit.SECONDS))
                        .as("인터럽트 표시가 남음")
                        .isTrue();

                threads.submit(service::refreshToday).get(DailyOpsStats.LOCK_WAIT.toSeconds() + 5, TimeUnit.SECONDS);
                assertThat(first.isDone()).isFalse();
            } finally {
                release.countDown();
            }
        }
        assertThat(output.getAll()).contains("InterruptedException").contains("앞선 기록이 3초 안에 끝나지 않음");
    }
}
