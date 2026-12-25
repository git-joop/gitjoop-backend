package com.gitjoop.acceptance.support;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assumptions.assumeThat;

import com.gitjoop.batch.collect.CollectStep;
import com.gitjoop.batch.collect.TrendingClient;
import com.gitjoop.batch.collect.TrendingItem;
import com.gitjoop.batch.detail.GitHubClient;
import com.gitjoop.batch.llm.LlmClient;
import com.gitjoop.core.intro.IntroVolume;
import com.gitjoop.core.port.OperatorAlertPort;
import com.gitjoop.core.run.DailyRunStatus;
import com.gitjoop.core.testsupport.DatabaseCleaner;
import com.gitjoop.core.testsupport.MutableClock;
import com.gitjoop.mail.send.MailSender;
import java.sql.Date;
import java.time.Clock;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationContext;

/**
 * TE-001 예시 인수 테스트: 앱 시작 → 가짜 Trending 수집 → 저장 확인.
 * 기본 클래스의 DB 초기화·시계·가짜 연동·데이터 준비 도우미가 동작하는지도 함께 확인한다.
 */
class AcceptanceBaseExampleTest extends AcceptanceTest {

    @Autowired
    ApplicationContext context;

    @Autowired
    TrendingClient trendingClient;

    @Autowired
    Clock appClock;

    @Autowired
    ObjectProvider<CollectStep> collectStep;

    @Test
    void 앱이_가짜_Trending으로_수집한_목록을_저장한다() {
        LocalDate today = clock.today();

        // 앱에 연결된 TrendingClient(가짜)로 수집하고 저장한다.
        List<TrendingItem> fetched = trendingClient.fetchDaily();
        TestData.SnapshotRef ref = data.successfulSnapshot(today, DailyRunStatus.COLLECTING, fetched);

        assertThat(trending.calls()).isEqualTo(1);
        assertThat(jdbc.queryForObject(
                        "select count(*) from trending_entry where snapshot_id = ?", Integer.class, ref.snapshotId()))
                .isEqualTo(TrendingFixtures.NORMAL_SIZE);
        Map<String, Object> first = jdbc.queryForMap("""
                select r.full_name, e.rank, e.total_stars, e.today_stars, e.language, s.success, d.run_date
                from trending_entry e
                join repository r on r.id = e.repo_id
                join trending_snapshot s on s.id = e.snapshot_id
                join daily_run d on d.id = s.run_id
                where e.snapshot_id = ? and e.rank = 1
                """, ref.snapshotId());
        TrendingItem expected = TrendingFixtures.item(1);
        assertThat(first)
                .containsEntry("full_name", expected.fullName())
                .containsEntry("total_stars", expected.totalStars())
                .containsEntry("today_stars", expected.todayStars())
                .containsEntry("language", expected.language())
                .containsEntry("success", true)
                .containsEntry("run_date", Date.valueOf(today));
        assertThat(NetworkGuard.install().externalRequests()).isEmpty();
    }

    /** BE-002가 CollectStep 구현을 넣으면 실제 수집 단계로 같은 흐름을 확인한다. 그 전에는 건너뛴다. */
    @Test
    void CollectStep_구현이_있으면_가짜_Trending으로_수집해_저장한다() {
        CollectStep step = collectStep.getIfAvailable();
        assumeThat(step).as("CollectStep 구현 빈 (BE-002)").isNotNull();

        long runId = data.run(clock.today(), DailyRunStatus.COLLECTING).getId();
        CollectStep.Result result = step.run(runId);

        assertThat(result).isEqualTo(CollectStep.Result.SUCCESS);
        assertThat(trending.calls()).isEqualTo(1);
        assertThat(jdbc.queryForObject("""
                select count(*) from trending_entry e join trending_snapshot s on s.id = e.snapshot_id
                where s.run_id = ? and s.period = 'DAILY' and s.success
                """, Integer.class, runId)).isEqualTo(TrendingFixtures.NORMAL_SIZE);
    }

    @Test
    void 외부_연동_빈은_가짜만_있다() {
        assertThat(context.getBeansOfType(TrendingClient.class)).containsOnlyKeys("fakeTrendingClient");
        assertThat(context.getBeansOfType(GitHubClient.class)).containsOnlyKeys("fakeGitHubClient");
        assertThat(context.getBeansOfType(LlmClient.class)).containsOnlyKeys("fakeLlmClient");
        assertThat(context.getBeansOfType(MailSender.class)).containsOnlyKeys("recordingMailSender");
        assertThat(context.getBeansOfType(OperatorAlertPort.class)).containsOnlyKeys("recordingOperatorAlerts");
        assertThat(appClock).isSameAs(clock);
    }

    @Test
    void 앱의_시계를_테스트가_움직인다() {
        assertThat(LocalDateTime.now(appClock)).isEqualTo(MutableClock.DEFAULT_START);

        clock.set(LocalDateTime.of(2026, 12, 1, 7, 49));
        clock.advance(Duration.ofMinutes(1));

        assertThat(LocalDateTime.now(appClock)).isEqualTo(LocalDateTime.of(2026, 12, 1, 7, 50));
        assertThat(clock.today()).isEqualTo(LocalDate.of(2026, 12, 1));
    }

    @Test
    void 테스트마다_DB가_비고_ID가_1부터_다시_시작한다() {
        data.successfulSnapshot(clock.today(), TrendingFixtures.items(10));
        assertThat(count("trending_entry")).isEqualTo(10);

        context.getBean(DatabaseCleaner.class).clean();

        assertThat(count("trending_entry")).isZero();
        assertThat(count("repository")).isZero();
        assertThat(count("daily_run")).isZero();
        assertThat(jdbc.queryForObject("select count(*) from flyway_schema_history", Integer.class))
                .isPositive();
        assertThat(data.run(clock.today(), DailyRunStatus.COLLECTING).getId()).isEqualTo(1L);
    }

    @Test
    void 데이터_준비_도우미로_지난_이력과_구독자를_만든다() {
        LocalDate today = clock.today();
        List<TestData.SnapshotRef> past = data.successfulSnapshotsUntilYesterday(3, TrendingFixtures.items(10));
        TestData.SnapshotRef failed = data.failedSnapshot(today.minusDays(4), "가짜 실패");
        data.fullIntroduction(past.getFirst().runId(), "owner1/repo1", 1);
        data.introduction(past.getLast().runId(), "owner2/repo2", 2, IntroVolume.SHORT);
        data.activeSubscriber("active@example.test");
        data.pendingSubscriber("pending@example.test", "hash-1", Duration.ofHours(24));

        assertThat(past)
                .extracting(TestData.SnapshotRef::date)
                .containsExactly(today.minusDays(3), today.minusDays(2), today.minusDays(1));
        assertThat(count("repository")).isEqualTo(10);
        assertThat(jdbc.queryForObject(
                        "select success from trending_snapshot where id = ?", Boolean.class, failed.snapshotId()))
                .isFalse();
        assertThat(jdbc.queryForObject(
                        "select i.final_volume from introduction i join daily_run r on r.id = i.run_id"
                                + " join repository p on p.id = i.repo_id where p.full_name = 'owner1/repo1' and r.run_date = ?",
                        String.class,
                        today.minusDays(3)))
                .isEqualTo("FULL");
        assertThat(jdbc.queryForList("select analysis_status from introduction order by rank", String.class))
                .containsExactly("DONE", "NOT_REQUIRED");
        assertThat(jdbc.queryForList("select status from subscriber order by email", String.class))
                .containsExactly("ACTIVE", "PENDING");
    }

    private int count(String table) {
        return jdbc.queryForObject("select count(*) from " + table, Integer.class);
    }
}
