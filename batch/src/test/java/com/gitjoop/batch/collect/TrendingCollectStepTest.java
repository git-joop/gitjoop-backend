package com.gitjoop.batch.collect;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.gitjoop.batch.collect.CollectStep.Result;
import com.gitjoop.core.repo.Repo;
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
import jakarta.persistence.EntityManager;
import java.io.InterruptedIOException;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CancellationException;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;

/**
 * BE-002·BE-018 수용 기준: 저장한 HTML·네트워크 오류로 수집하고 DB에 남은 결과를 확인한다 (postgres:18 + Flyway V1).
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import({
    PostgresContainerConfiguration.class,
    TrendingCollectStep.class,
    PreviousCollectionFinder.class,
    TrendingListWriter.class,
    WeeklyTrendingCollector.class,
    TrendingCollectStepTest.Config.class
})
class TrendingCollectStepTest {

    static final Instant NOW = Instant.parse("2026-11-28T20:00:00Z"); // 2026-11-29 05:00 KST
    static final Clock CLOCK = Clock.fixed(NOW, ZoneId.of("Asia/Seoul"));

    /** 테스트마다 응답을 바꾸고 요청 수를 세는 가짜 클라이언트. */
    static class ScriptedTrendingClient implements TrendingClient {
        final AtomicInteger calls = new AtomicInteger();
        Supplier<List<TrendingItem>> response = List::of;

        @Override
        public List<TrendingItem> fetchDaily() {
            calls.incrementAndGet();
            return response.get();
        }

        @Override
        public List<TrendingItem> fetchWeekly(LocalDate runDate) {
            throw new TrendingFetchException("가짜 주간 네트워크 오류");
        }
    }

    @TestConfiguration(proxyBeanMethods = false)
    static class Config {
        @Bean
        ScriptedTrendingClient trendingClient() {
            return new ScriptedTrendingClient();
        }

        @Bean
        Clock clock() {
            return CLOCK;
        }
    }

    @Autowired
    CollectStep step;

    @Autowired
    ScriptedTrendingClient client;

    @Autowired
    PreviousCollectionFinder previousCollection;

    @Autowired
    DailyRunRepository runs;

    @Autowired
    TrendingSnapshotRepository snapshots;

    @Autowired
    TrendingEntryRepository entries;

    @Autowired
    RepoRepository repos;

    @Autowired
    TrendingListWriter writer;

    @Autowired
    WeeklyTrendingCollector weekly;

    @Autowired
    EntityManager em;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    PlatformTransactionManager transactionManager;

    /** DB 컨테이너는 다른 테스트 컨텍스트와 함께 쓰므로(TE-009) 남은 행을 비운다. 테스트 트랜잭션과 함께 되돌려진다. */
    @BeforeEach
    void reset() {
        new DatabaseCleaner(jdbc).clean();
        client.calls.set(0);
    }

    /** 인터럽트 테스트가 실패해도 다음 테스트에 인터럽트 표시가 남지 않게 한다. */
    @AfterEach
    void clearInterrupt() {
        Thread.interrupted();
    }

    @Test
    void Trending_요청_도중_인터럽트되면_중단하고_스냅샷을_만들지_않는다() {
        // 앱 종료로 인터럽트되면 HTTP 클라이언트가 연결 오류처럼 바꿔 던지고 표시는 켜진 채다
        client.response = () -> {
            Thread.currentThread().interrupt();
            throw new TrendingFetchException("Trending 요청 실패", new InterruptedIOException("interrupted"));
        };
        DailyRun run = run("2026-11-29");

        assertThatThrownBy(() -> step.run(run.getId())).isInstanceOf(CancellationException.class);
        assertThat(Thread.interrupted()).as("인터럽트 표시는 켜진 채").isTrue();

        em.flush();
        em.clear();
        assertThat(snapshots.findByRun(runs.findById(run.getId()).orElseThrow()))
                .isEmpty();
        assertThat(snapshots.count()).isZero();
    }

    private DailyRun run(String date) {
        return runs.save(new DailyRun(LocalDate.parse(date), DailyRunStatus.COLLECTING, NOW));
    }

    private void respond(String samplePath) {
        String html = TrendingSamples.read(samplePath);
        client.response = () -> TrendingHtmlParser.parse(html, TrendingPeriod.DAILY);
    }

    private TrendingSnapshot snapshotOf(DailyRun run) {
        em.flush();
        em.clear();
        return snapshots.findByRun(runs.findById(run.getId()).orElseThrow()).orElseThrow();
    }

    @Test
    void 정상_HTML이면_목록_전체를_저장하고_성공으로_기록한다() {
        respond(TrendingSamples.DAILY);
        DailyRun run = run("2026-11-29");

        assertThat(step.run(run.getId())).isEqualTo(Result.SUCCESS);

        TrendingSnapshot snapshot = snapshotOf(run);
        assertThat(snapshot.isSuccess()).isTrue();
        assertThat(snapshot.getFailureReason()).isNull();
        assertThat(snapshot.getEntryCount()).isEqualTo(16);
        assertThat(snapshot.getCollectedAt()).isEqualTo(NOW);

        List<TrendingItem> expected =
                TrendingHtmlParser.parse(TrendingSamples.read(TrendingSamples.DAILY), TrendingPeriod.DAILY);
        List<TrendingEntry> saved = entries.findBySnapshotOrderByRankAsc(snapshot);
        assertThat(saved).hasSize(16);
        assertThat(saved)
                .extracting(e -> new TrendingItem(
                        e.getRank(),
                        e.getRepo().getFullName(),
                        e.getDescription(),
                        e.getLanguage(),
                        e.getTotalStars(),
                        e.getTodayStars()))
                .containsExactlyElementsOf(expected);

        Repo first = repos.findByFullName("elementalsouls/Claude-BugHunter").orElseThrow();
        assertThat(first.getOwner()).isEqualTo("elementalsouls");
        assertThat(first.getName()).isEqualTo("Claude-BugHunter");
        assertThat(first.getFirstSeenDate()).isEqualTo(LocalDate.parse("2026-11-29"));
        assertThat(repos.count()).isEqualTo(16);
        assertThat(client.calls).hasValue(1);
    }

    @Test
    void 이미_본_레포는_repository_행을_다시_만들지_않는다() {
        respond(TrendingSamples.DAILY);
        DailyRun day1 = run("2026-11-28");
        DailyRun day2 = run("2026-11-29");

        step.run(day1.getId());
        step.run(day2.getId());

        assertThat(repos.count()).isEqualTo(16);
        assertThat(repos.findByFullName("obra/superpowers").orElseThrow().getFirstSeenDate())
                .isEqualTo(LocalDate.parse("2026-11-28"));
        assertThat(runs.findById(day2.getId()).orElseThrow().getPreviousSuccessRunDate())
                .isEqualTo(LocalDate.parse("2026-11-28"));
        assertThat(runs.findById(day1.getId()).orElseThrow().getPreviousSuccessRunDate())
                .isNull();
    }

    @Test
    void 레포가_9개면_실패로_기록하고_직전_수집에_나오지_않는다() {
        assertFailedAndHiddenFromPrevious(TrendingSamples.NINE_REPOS, "10개 미만");
    }

    @Test
    void 스타_수가_빈_항목이_있으면_실패로_기록하고_직전_수집에_나오지_않는다() {
        assertFailedAndHiddenFromPrevious(TrendingSamples.BLANK_STARS, "cursor/plugins");
    }

    @Test
    void 네트워크_오류면_실패로_기록하고_직전_수집에_나오지_않는다() {
        client.response = () -> {
            throw new TrendingFetchException("connect timed out");
        };
        assertFailedAndHiddenFromPrevious(null, "네트워크 오류");
    }

    private void assertFailedAndHiddenFromPrevious(String failingSample, String reasonContains) {
        respond(TrendingSamples.DAILY);
        DailyRun good = run("2026-11-27");
        assertThat(step.run(good.getId())).isEqualTo(Result.SUCCESS);
        client.calls.set(0);

        if (failingSample != null) {
            respond(failingSample);
        } else {
            Supplier<List<TrendingItem>> error = () -> {
                throw new TrendingFetchException("connect timed out");
            };
            client.response = error;
        }
        DailyRun bad = run("2026-11-28");
        long reposBefore = repos.count();

        assertThat(step.run(bad.getId())).isEqualTo(Result.FAILED);

        // 실패로 기록된다. 항목·레포 행은 만들지 않는다.
        TrendingSnapshot snapshot = snapshotOf(bad);
        assertThat(snapshot.isSuccess()).isFalse();
        assertThat(snapshot.getFailureReason()).contains(reasonContains);
        assertThat(entries.findBySnapshotOrderByRankAsc(snapshot)).isEmpty();
        assertThat(repos.count()).isEqualTo(reposBefore);

        // 실패해도 다시 요청하지 않는다(요청 횟수 1). 같은 run을 다시 돌려도 요청하지 않는다.
        assertThat(client.calls).hasValue(1);
        assertThat(step.run(bad.getId())).isEqualTo(Result.FAILED);
        assertThat(client.calls).hasValue(1);

        // 실패한 스냅샷은 이후 "직전 수집" 조회에 나오지 않는다.
        assertThat(previousCollection.findBefore(LocalDate.parse("2026-11-29")))
                .hasValueSatisfying(
                        s -> assertThat(s.getId()).isEqualTo(snapshotOf(good).getId()));
        assertThat(previousCollection.findBefore(LocalDate.parse("2026-11-27"))).isEmpty();
    }

    @Test
    void 성공한_run을_다시_돌려도_다시_요청하지_않는다() {
        respond(TrendingSamples.DAILY);
        DailyRun run = run("2026-11-29");

        step.run(run.getId());
        assertThat(step.run(run.getId())).isEqualTo(Result.SUCCESS);

        assertThat(client.calls).hasValue(1);
        assertThat(entries.count()).isEqualTo(16);
    }

    @Test
    void 실제_클라이언트도_실패하면_요청_1번으로_끝난다() {
        try (StubTrendingServer server = new StubTrendingServer(500, "")) {
            CollectStep realStep = new TrendingCollectStep(
                    new JsoupTrendingClient(server.url(), server.url()),
                    runs,
                    snapshots,
                    writer,
                    weekly,
                    previousCollection,
                    CLOCK,
                    transactionManager);
            DailyRun run = run("2026-11-29");

            assertThat(realStep.run(run.getId())).isEqualTo(Result.FAILED);
            assertThat(server.requests()).isEqualTo(1);
            assertThat(snapshotOf(run).getFailureReason()).contains("네트워크 오류");
        }
    }

    @Test
    void local_가짜로_연속된_두_날짜를_수집하면_두_번째_날에_신규_진입이_있다() {
        CollectStep localStep = new TrendingCollectStep(
                new LocalFakeTrendingClient(CLOCK),
                runs,
                snapshots,
                writer,
                weekly,
                previousCollection,
                CLOCK,
                transactionManager);
        DailyRun day1 = run("2026-11-29");
        DailyRun day2 = run("2026-11-30");

        assertThat(localStep.run(day1.getId())).isEqualTo(Result.SUCCESS);
        assertThat(localStep.run(day2.getId())).isEqualTo(Result.SUCCESS);

        TrendingSnapshot previous =
                previousCollection.findBefore(LocalDate.parse("2026-11-30")).orElseThrow();
        assertThat(previous.getRun().getRunDate()).isEqualTo(LocalDate.parse("2026-11-29"));
        Set<String> previousNames = names(previous);
        Set<String> todayNames = names(snapshotOf(day2));
        Set<String> newEntries =
                todayNames.stream().filter(n -> !previousNames.contains(n)).collect(Collectors.toSet());
        assertThat(newEntries).isNotEmpty();
    }

    private Set<String> names(TrendingSnapshot snapshot) {
        return entries.findBySnapshotOrderByRankAsc(snapshot).stream()
                .map(e -> e.getRepo().getFullName())
                .collect(Collectors.toSet());
    }
}
