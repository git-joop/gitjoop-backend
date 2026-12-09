package com.gitjoop.core.run;

import static org.assertj.core.api.Assertions.assertThat;

import com.gitjoop.core.testsupport.DatabaseCleaner;
import com.gitjoop.core.testsupport.PostgresContainerConfiguration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.TestPropertySource;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * BE-031: {@code run_alert} 저장과 {@link RunAlertRepository#markIfAbsent}(처음만 {@code true}, 바로 커밋, run 삭제 시 함께 삭제).
 * {@code REQUIRES_NEW} 커밋을 보려고 테스트 트랜잭션은 쓰지 않는다.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import(PostgresContainerConfiguration.class)
@TestPropertySource(properties = "spring.jpa.hibernate.ddl-auto=validate")
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class RunAlertRepositoryTest {

    private static final Instant NOW = Instant.parse("2026-12-01T22:10:00Z");
    private static final LocalDate DAY = LocalDate.of(2026, 12, 2);

    @Autowired
    RunAlertRepository alerts;

    @Autowired
    DailyRunRepository runs;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    PlatformTransactionManager transactionManager;

    long runId;

    @BeforeEach
    void setUp() {
        new DatabaseCleaner(jdbc).clean();
        runId = runs.saveAndFlush(new DailyRun(DAY, DailyRunStatus.ANALYZING, NOW))
                .getId();
    }

    @Test
    void 처음_기록하면_true이고_같은_키는_다시_기록하지_않는다() {
        assertThat(alerts.markIfAbsent(runId, "ALL_SHORT", NOW)).isTrue();
        assertThat(alerts.markIfAbsent(runId, "ALL_SHORT", NOW.plusSeconds(60))).isFalse();
        assertThat(alerts.markIfAbsent(runId, "STEP_FAILED:FETCHING_DETAIL", NOW))
                .isTrue();
        assertThat(alerts.markIfAbsent(runId, "STEP_FAILED:ANALYZING", NOW)).isTrue();

        RunAlert saved = alerts.findById(new RunAlert.Key(runId, "ALL_SHORT")).orElseThrow();
        assertThat(saved.getAlertedAt()).isEqualTo(NOW);
        assertThat(alerts.count()).isEqualTo(3);
    }

    @Test
    void 바깥_트랜잭션이_롤백돼도_기록은_커밋되어_남는다() {
        TransactionTemplate tx = new TransactionTemplate(transactionManager);
        try {
            tx.executeWithoutResult(status -> {
                assertThat(alerts.markIfAbsent(runId, "ALL_SHORT", NOW)).isTrue();
                status.setRollbackOnly();
            });
        } catch (RuntimeException ignored) {
            // 롤백만 확인한다
        }
        assertThat(jdbc.queryForObject(
                        "select count(*) from run_alert where run_id = ? and alert_key = 'ALL_SHORT'",
                        Integer.class,
                        runId))
                .isEqualTo(1);
    }

    @Test
    void 동시에_불려도_한_쪽만_true다() throws Exception {
        int threads = 4;
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CountDownLatch start = new CountDownLatch(1);
        try {
            List<Future<Boolean>> results = new ArrayList<>();
            for (int i = 0; i < threads; i++) {
                Callable<Boolean> mark = () -> {
                    start.await();
                    return alerts.markIfAbsent(runId, "STEP_FAILED:SELECTING", NOW);
                };
                results.add(pool.submit(mark));
            }
            start.countDown();
            int trues = 0;
            for (Future<Boolean> r : results) {
                trues += r.get() ? 1 : 0;
            }
            assertThat(trues).isEqualTo(1);
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    void daily_run을_지우면_기록도_함께_지워진다() {
        alerts.markIfAbsent(runId, "ALL_SHORT", NOW);
        jdbc.update("delete from daily_run where id = ?", runId);
        assertThat(jdbc.queryForObject("select count(*) from run_alert", Integer.class))
                .isZero();
    }
}
