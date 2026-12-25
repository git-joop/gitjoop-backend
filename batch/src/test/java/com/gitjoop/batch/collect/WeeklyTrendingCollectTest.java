package com.gitjoop.batch.collect;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.doThrow;

import com.gitjoop.batch.collect.CollectStep.Result;
import com.gitjoop.core.repo.RepoRepository;
import com.gitjoop.core.run.DailyRun;
import com.gitjoop.core.run.DailyRunRepository;
import com.gitjoop.core.run.DailyRunStatus;
import com.gitjoop.core.testsupport.DatabaseCleaner;
import com.gitjoop.core.testsupport.PostgresContainerConfiguration;
import com.gitjoop.core.trending.TrendingEntry;
import com.gitjoop.core.trending.TrendingEntryRepository;
import com.gitjoop.core.trending.TrendingPeriod;
import com.gitjoop.core.trending.TrendingSnapshot;
import com.gitjoop.core.trending.TrendingSnapshotRepository;
import java.io.InterruptedIOException;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.CancellationException;
import java.util.function.Supplier;
import java.util.stream.IntStream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * BE-111 수용 기준: daily를 저장한 뒤 주간 목록을 저장하고, 주간의 어떤 실패도 단계 결과와 daily 행을 바꾸지 않는다.
 * 저장 실패가 실제로 되돌려지는지 보려고 테스트 트랜잭션 없이 돌린다.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@ExtendWith(OutputCaptureExtension.class)
@Import({
    PostgresContainerConfiguration.class,
    TrendingCollectStep.class,
    WeeklyTrendingCollector.class,
    TrendingListWriter.class,
    PreviousCollectionFinder.class,
    WeeklyTrendingCollectTest.Config.class
})
class WeeklyTrendingCollectTest {

    /** 2026-12-25 05:00 KST. UTC로는 아직 전날이다. */
    private static final Instant NOW = Instant.parse("2026-12-24T20:00:00Z");

    private static final LocalDate TODAY = LocalDate.of(2026, 12, 25);

    static class ScriptedClient implements TrendingClient {
        int dailyCalls;
        int weeklyCalls;
        Supplier<List<TrendingItem>> daily = List::of;
        Supplier<List<TrendingItem>> weekly = List::of;

        @Override
        public List<TrendingItem> fetchDaily() {
            dailyCalls++;
            return daily.get();
        }

        @Override
        public List<TrendingItem> fetchWeekly(LocalDate runDate) {
            weeklyCalls++;
            return weekly.get();
        }
    }

    @TestConfiguration(proxyBeanMethods = false)
    static class Config {
        @Bean
        ScriptedClient trendingClient() {
            return new ScriptedClient();
        }

        @Bean
        Clock clock() {
            return Clock.fixed(NOW, ZoneId.of("UTC"));
        }
    }

    @Autowired
    CollectStep step;

    @Autowired
    ScriptedClient client;

    @Autowired
    DailyRunRepository runs;

    @MockitoSpyBean
    TrendingSnapshotRepository snapshots;

    @Autowired
    TrendingEntryRepository entries;

    @MockitoSpyBean
    RepoRepository repos;

    @Autowired
    JdbcTemplate jdbc;

    @BeforeEach
    void reset() {
        new DatabaseCleaner(jdbc).clean();
        client.dailyCalls = 0;
        client.weeklyCalls = 0;
        client.daily = () -> items("daily", 12, 10);
        client.weekly = () -> items("weekly", 11, 700);
    }

    @AfterEach
    void clean() {
        Thread.interrupted();
        new DatabaseCleaner(jdbc).clean();
    }

    private static List<TrendingItem> items(String owner, int count, int stars) {
        return IntStream.rangeClosed(1, count)
                .mapToObj(i -> new TrendingItem(i, owner + "/repo" + i, "설명", "Java", 10_000 + i, stars + i))
                .toList();
    }

    private static List<TrendingItem> networkError() {
        throw new TrendingFetchException("connect timed out");
    }

    private long run(LocalDate date) {
        DailyRun run = runs.save(new DailyRun(date, DailyRunStatus.COLLECTING, NOW));
        return Objects.requireNonNull(run.getId());
    }

    private TrendingSnapshot snapshot(long runId, TrendingPeriod period) {
        return snapshots
                .findByRunAndPeriod(runs.findById(runId).orElseThrow(), period)
                .orElseThrow();
    }

    private int rows(TrendingPeriod period) {
        return Objects.requireNonNull(jdbc.queryForObject(
                "select count(*) from trending_snapshot where period = ?", Integer.class, period.name()));
    }

    private List<Integer> stars(long runId, TrendingPeriod period) {
        return entries.findBySnapshotOrderByRankAsc(snapshot(runId, period)).stream()
                .map(TrendingEntry::getTodayStars)
                .toList();
    }

    private void assertDailyUntouched(long runId) {
        TrendingSnapshot daily = snapshot(runId, TrendingPeriod.DAILY);
        assertThat(daily.isSuccess()).isTrue();
        assertThat(daily.getEntryCount()).isEqualTo(12);
        assertThat(stars(runId, TrendingPeriod.DAILY)).hasSize(12).startsWith(11, 12);
    }

    private void assertWeeklyFailed(long runId, String reason) {
        TrendingSnapshot weekly = snapshot(runId, TrendingPeriod.WEEKLY);
        assertThat(weekly.isSuccess()).isFalse();
        assertThat(weekly.getFailureReason()).contains(reason);
        assertThat(stars(runId, TrendingPeriod.WEEKLY)).isEmpty();
        assertThat(jdbc.queryForObject("select count(*) from repository where owner = 'weekly'", Integer.class))
                .isZero();
    }

    @Test
    void daily를_커밋한_뒤_주간을_받아_종류마다_성공_행_1개와_이번_주_스타를_저장한다() {
        client.weekly = () -> {
            assertThat(rows(TrendingPeriod.DAILY)).as("다른 연결에서도 보임").isEqualTo(1);
            return items("weekly", 11, 700);
        };
        long runId = run(TODAY);

        assertThat(step.run(runId)).isEqualTo(Result.SUCCESS);

        assertDailyUntouched(runId);
        TrendingSnapshot weekly = snapshot(runId, TrendingPeriod.WEEKLY);
        assertThat(weekly.isSuccess()).isTrue();
        assertThat(weekly.getEntryCount()).isEqualTo(11);
        assertThat(weekly.getCollectedAt()).isEqualTo(NOW);
        assertThat(stars(runId, TrendingPeriod.WEEKLY)).hasSize(11).startsWith(701, 702);
        assertThat(rows(TrendingPeriod.DAILY)).isEqualTo(1);
        assertThat(rows(TrendingPeriod.WEEKLY)).isEqualTo(1);
        assertThat(repos.findByFullName("weekly/repo11")).isPresent();
    }

    @Test
    void 주간_요청이_네트워크_오류면_실패_행과_WARN만_남고_단계는_성공이다(CapturedOutput output) {
        client.weekly = WeeklyTrendingCollectTest::networkError;
        long runId = run(TODAY);

        assertThat(step.run(runId)).isEqualTo(Result.SUCCESS);

        assertDailyUntouched(runId);
        assertWeeklyFailed(runId, "네트워크 오류: connect timed out");
        assertThat(output.getAll().lines().filter(l -> l.contains("주간 목록 수집 실패")))
                .singleElement()
                .satisfies(l -> assertThat(l).contains("WARN"));
    }

    @Test
    void 주간_목록이_9개면_실패_행만_남고_단계는_성공이다() {
        client.weekly = () -> items("weekly", 9, 700);
        long runId = run(TODAY);

        assertThat(step.run(runId)).isEqualTo(Result.SUCCESS);

        assertDailyUntouched(runId);
        assertWeeklyFailed(runId, "10개 미만: 9개");
    }

    @Test
    void 주간_저장_중_예외면_저장하던_것을_되돌리고_실패_행을_남기며_단계는_성공이다() {
        doThrow(new DataAccessResourceFailureException("가짜 저장 오류")).when(repos).findByFullName("weekly/repo5");
        long runId = run(TODAY);

        assertThat(step.run(runId)).isEqualTo(Result.SUCCESS);

        assertDailyUntouched(runId);
        assertWeeklyFailed(runId, "저장 오류: DataAccessResourceFailureException");
    }

    @Test
    void 실패_행_저장까지_실패하면_ERROR_로그만_남고_단계는_성공이다(CapturedOutput output) {
        doThrow(new DataAccessResourceFailureException("가짜 저장 오류"))
                .when(snapshots)
                .save(argThat(s -> s != null && s.getPeriod() == TrendingPeriod.WEEKLY));
        long runId = run(TODAY);

        assertThat(step.run(runId)).isEqualTo(Result.SUCCESS);

        assertDailyUntouched(runId);
        assertThat(rows(TrendingPeriod.WEEKLY)).isZero();
        assertThat(output.getAll().lines().filter(l -> l.contains("주간 목록 수집 결과를 기록하지 못함")))
                .singleElement()
                .satisfies(l -> assertThat(l).contains("ERROR"));
    }

    @Test
    void 이미_있는지_확인하다_예외가_나도_단계는_성공이다() {
        doThrow(new DataAccessResourceFailureException("가짜 조회 오류"))
                .when(snapshots)
                .existsByRunAndPeriod(any(), any());
        long runId = run(TODAY);

        assertThat(step.run(runId)).isEqualTo(Result.SUCCESS);
        assertDailyUntouched(runId);
        assertThat(client.weeklyCalls).isZero();
    }

    @Test
    void daily가_실패해도_주간은_저장되고_단계는_실패다() {
        client.daily = WeeklyTrendingCollectTest::networkError;
        long runId = run(TODAY);

        assertThat(step.run(runId)).isEqualTo(Result.FAILED);

        assertThat(snapshot(runId, TrendingPeriod.DAILY).isSuccess()).isFalse();
        assertThat(snapshot(runId, TrendingPeriod.WEEKLY).isSuccess()).isTrue();
        assertThat(stars(runId, TrendingPeriod.WEEKLY)).hasSize(11);
    }

    @Test
    void 같은_날_다시_부르면_주간이_성공이든_실패든_다시_요청하지_않는다() {
        long today = run(TODAY);
        step.run(today);
        assertThat(step.run(today)).isEqualTo(Result.SUCCESS);
        assertThat(client.weeklyCalls).isEqualTo(1);

        new DatabaseCleaner(jdbc).clean();
        client.weekly = WeeklyTrendingCollectTest::networkError;
        long failed = run(TODAY);
        step.run(failed);
        assertThat(step.run(failed)).isEqualTo(Result.SUCCESS);
        assertThat(client.weeklyCalls).isEqualTo(2);
        assertThat(rows(TrendingPeriod.WEEKLY)).isEqualTo(1);
    }

    @Test
    void 지난_날짜로_부르면_주간을_요청하지_않는다() {
        long runId = run(TODAY.minusDays(1));

        assertThat(step.run(runId)).isEqualTo(Result.SUCCESS);

        assertDailyUntouched(runId);
        assertThat(client.weeklyCalls).isZero();
        assertThat(rows(TrendingPeriod.WEEKLY)).isZero();
    }

    @Test
    void 주간_요청_중_인터럽트되면_중단하고_다시_부르면_주간만_받는다() {
        client.weekly = () -> {
            Thread.currentThread().interrupt();
            throw new TrendingFetchException("Trending 요청 실패", new InterruptedIOException("interrupted"));
        };
        long runId = run(TODAY);

        assertThatThrownBy(() -> step.run(runId)).isInstanceOf(CancellationException.class);
        assertThat(Thread.interrupted()).as("인터럽트 표시는 켜진 채").isTrue();
        assertDailyUntouched(runId);
        assertThat(rows(TrendingPeriod.WEEKLY)).isZero();

        client.dailyCalls = 0;
        client.weeklyCalls = 0;
        client.weekly = () -> items("weekly", 11, 700);
        assertThat(step.run(runId)).isEqualTo(Result.SUCCESS);
        assertThat(Map.of("daily", client.dailyCalls, "weekly", client.weeklyCalls))
                .isEqualTo(Map.of("daily", 0, "weekly", 1));
        assertThat(snapshot(runId, TrendingPeriod.WEEKLY).isSuccess()).isTrue();
    }

    @Test
    void 주간_저장_중_인터럽트되면_실패로_기록하지_않고_중단한다() {
        doThrow(new DataAccessResourceFailureException("인터럽트된 연결")).when(repos).findByFullName("weekly/repo5");
        client.weekly = () -> {
            Thread.currentThread().interrupt();
            return items("weekly", 11, 700);
        };
        long runId = run(TODAY);

        assertThatThrownBy(() -> step.run(runId)).isInstanceOf(CancellationException.class);
        assertThat(Thread.interrupted()).isTrue();
        assertThat(rows(TrendingPeriod.WEEKLY)).isZero();
    }
}
