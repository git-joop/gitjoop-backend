package com.gitjoop.batch.repoinfo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;

import com.gitjoop.core.intro.IntroVolume;
import com.gitjoop.core.intro.Introduction;
import com.gitjoop.core.intro.IntroductionRepository;
import com.gitjoop.core.port.AlertType;
import com.gitjoop.core.repo.Repo;
import com.gitjoop.core.repo.RepoDailyStatRepository;
import com.gitjoop.core.repo.RepoRepository;
import com.gitjoop.core.run.DailyRun;
import com.gitjoop.core.run.DailyRunRepository;
import com.gitjoop.core.run.DailyRunStatus;
import com.gitjoop.core.testsupport.DatabaseCleaner;
import com.gitjoop.core.testsupport.MutableClock;
import com.gitjoop.core.testsupport.PostgresContainerConfiguration;
import com.gitjoop.core.testsupport.TestGitjoopProperties;
import com.gitjoop.core.trending.TrendingEntry;
import com.gitjoop.core.trending.TrendingEntryRepository;
import com.gitjoop.core.trending.TrendingPeriod;
import com.gitjoop.core.trending.TrendingSnapshot;
import com.gitjoop.core.trending.TrendingSnapshotRepository;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.CancellationException;
import java.util.stream.IntStream;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;

/** BE-112 수용 기준: 03:30 갱신 때 레포마다 하루 기록 1행을 쌓는다(02-architecture.md §2.7 ④). */
@SpringBootTest(
        classes = RepoInfoRefresherTest.App.class,
        properties = {
            TestGitjoopProperties.PUBLIC_BASE_URL,
            TestGitjoopProperties.OPERATOR_ADDRESS,
            TestGitjoopProperties.FROM_ADDRESS
        })
@Import(PostgresContainerConfiguration.class)
class RepoDailyStatRefreshTest {

    static final LocalDate SENT_DAY = LocalDate.of(2026, 10, 1);
    static final LocalDate TODAY = LocalDate.of(2026, 12, 12);

    record Row(
            String fullName,
            LocalDate date,
            Instant fetchedAt,
            int stars,
            int forks,
            int openIssues,
            @Nullable Instant pushedAt,
            String topics) {}

    @Autowired
    RepoInfoRefresher refresher;

    @Autowired
    FakeRepoInfoClient client;

    @Autowired
    FakeRepoImageClient images;

    @Autowired
    RepoInfoRefresherTest.RecordingAlerts alerts;

    @Autowired
    RepoInfoRefresherTest.RecordingPauser pauser;

    @Autowired
    MutableClock clock;

    @Autowired
    RepoRepository repos;

    @MockitoSpyBean
    RepoDailyStatRepository dailyStats;

    @MockitoSpyBean
    TrendingEntryRepository entries;

    @Autowired
    TrendingSnapshotRepository snapshots;

    @Autowired
    DailyRunRepository runs;

    @Autowired
    IntroductionRepository introductions;

    @Autowired
    JdbcTemplate jdbc;

    DailyRun sentRun;

    @BeforeEach
    void setUp() {
        new DatabaseCleaner(jdbc).clean();
        client.reset();
        images.reset();
        alerts.sent.clear();
        pauser.pauses.clear();
        clock.set(TODAY, LocalTime.of(3, 30));
        sentRun = runs.save(new DailyRun(SENT_DAY, DailyRunStatus.SENT, clock.instant()));
    }

    @AfterEach
    void clearInterrupt() {
        Thread.interrupted();
    }

    @Test
    void 아카이브_레포와_어제_daily_25위와_어제_weekly에만_있던_레포마다_그날_행이_1개씩_있고_값이_응답과_같다() {
        archived("octo/cat");
        DailyRun yesterday = run(TODAY.minusDays(1));
        listed(yesterday, TrendingPeriod.DAILY, true, 25, "octo/daily25");
        listed(yesterday, TrendingPeriod.WEEKLY, true, 3, "octo/weekly");
        repo("octo/never", true);

        assertThat(refresher.refresh()).contains(new RepoInfoRefresher.Summary(1, 1, 0, 0));

        assertThat(rows())
                .containsExactly(
                        expected("octo/cat", TODAY, 777),
                        expected("octo/daily25", TODAY, 777),
                        expected("octo/weekly", TODAY, 777));
    }

    @Test
    void 아카이브_레포가_목록에도_있으면_한_번만_부르고_행도_하나다() {
        archived("octo/cat");
        TrendingSnapshot daily = snapshot(run(TODAY.minusDays(1)), TrendingPeriod.DAILY, true);
        entry(daily, 1, reload("octo/cat"));

        refresher.refresh();

        assertThat(client.calls).containsExactly(List.of("ids", "octo/cat"));
        assertThat(rows()).containsExactly(expected("octo/cat", TODAY, 777));
    }

    @Test
    void 마지막으로_목록에_있던_날이_30일_전이면_대상이고_31일_전이거나_실패한_스냅샷이면_아니다() {
        listed(run(TODAY.minusDays(30)), TrendingPeriod.DAILY, true, 1, "octo/day30");
        listed(run(TODAY.minusDays(31)), TrendingPeriod.WEEKLY, true, 1, "octo/day31");
        listed(run(TODAY.minusDays(1)), TrendingPeriod.DAILY, false, 1, "octo/failed");

        refresher.refresh();

        assertThat(rows()).containsExactly(expected("octo/day30", TODAY, 777));
    }

    @Test
    void 다음_날_갱신하면_새_행이_생기고_전날_행은_그대로다() {
        archived("octo/cat");
        listed(run(TODAY.minusDays(1)), TrendingPeriod.DAILY, true, 1, "octo/other");
        refresher.refresh();
        List<Row> firstDay = rows();
        client.stars = 999;
        clock.set(TODAY.plusDays(1), LocalTime.of(3, 30));

        refresher.refresh();

        assertThat(rows())
                .containsAll(firstDay)
                .contains(expected("octo/cat", TODAY.plusDays(1), 999), expected("octo/other", TODAY.plusDays(1), 999))
                .hasSize(4);
    }

    @Test
    void 같은_날_다시_갱신하면_레포_정보만_바뀌고_하루_기록은_그대로다() {
        archived("octo/cat");
        listed(run(TODAY.minusDays(1)), TrendingPeriod.DAILY, true, 1, "octo/other");
        refresher.refresh();
        List<Row> before = rows();
        client.stars = 999;
        client.dailyStat = new FetchedDailyStat(1, 2, null);
        clock.set(TODAY, LocalTime.of(14, 0));

        refresher.refresh();

        assertThat(before).hasSize(2);
        assertThat(rows()).isEqualTo(before);
        assertThat(reload("octo/cat").getStars()).isEqualTo(999);
    }

    @Test
    void 응답이_null인_레포와_두_번_실패한_묶음의_레포만_그날_행이_없다() {
        archived("octo/cat");
        archived("octo/gone");
        TrendingSnapshot daily = snapshot(run(TODAY.minusDays(1)), TrendingPeriod.DAILY, true);
        List<String> names = IntStream.rangeClosed(1, 101)
                .mapToObj(i -> String.format("other/r%03d", i))
                .toList();
        for (int i = 0; i < names.size(); i++) {
            entry(daily, i + 1, repo(names.get(i), true));
        }
        client.missing.addAll(List.of("octo/gone", "other/r101"));
        client.failingCalls.addAll(List.of(2, 3));

        refresher.refresh();

        assertThat(client.calls).extracting(List::size).containsExactly(3, 51, 51, 51, 2);
        assertThat(pauser.pauses).containsExactly(Duration.ofSeconds(30));
        assertThat(rows())
                .extracting(Row::fullName)
                .hasSize(51)
                .startsWith("octo/cat", "other/r051")
                .endsWith("other/r100");
        assertThat(alerts.sent).isEmpty();
    }

    @Test
    void 아카이브가_아닌_레포는_정보_칸과_실패_횟수와_이미지를_건드리지_않고_node_id만_채운다() {
        TrendingSnapshot daily = snapshot(run(TODAY.minusDays(1)), TrendingPeriod.DAILY, true);
        entry(daily, 1, repo("octo/noid", false));
        entry(daily, 2, repo("octo/gone", false));
        client.customImages.put("octo/noid", "https://repository-images.githubusercontent.com/1/aaa");
        client.missing.add("octo/gone");

        refresher.refresh();

        Repo noId = reload("octo/noid");
        assertThat(noId.getGithubNodeId()).isEqualTo(FakeRepoInfoClient.nodeIdOf("octo/noid"));
        assertThat(jdbc.queryForObject(
                        "select count(*) from repository where info_date is null and stars is null"
                                + " and topics is null and language is null and github_description is null"
                                + " and license_spdx is null and license_name is null and info_fail_streak = 0",
                        Integer.class))
                .isEqualTo(2);
        assertThat(reload("octo/gone").getGithubNodeId()).isNull();
        assertThat(images.calls).isEmpty();
        assertThat(rows()).containsExactly(expected("octo/noid", TODAY, 777));
    }

    @Test
    void 아카이브_레포를_받았고_그_밖의_대상이_모두_실패하면_알림이_없다() {
        archived("octo/cat");
        listed(run(TODAY.minusDays(1)), TrendingPeriod.DAILY, true, 1, "octo/other");
        client.failingCalls.addAll(List.of(2, 3));

        assertThat(refresher.refresh()).contains(new RepoInfoRefresher.Summary(1, 1, 0, 0));

        assertThat(client.calls).hasSize(3);
        assertThat(rows()).containsExactly(expected("octo/cat", TODAY, 777));
        assertThat(alerts.sent).isEmpty();
    }

    @Test
    void 아카이브_레포를_모두_못_받으면_그_밖의_대상을_받아도_알림이_1통이다() {
        archived("octo/cat");
        listed(run(TODAY.minusDays(1)), TrendingPeriod.DAILY, true, 1, "octo/other");
        client.failingCalls.addAll(List.of(1, 2));

        assertThat(refresher.refresh()).contains(new RepoInfoRefresher.Summary(1, 0, 0, 1));

        assertThat(alerts.sent).singleElement().satisfies(a -> {
            assertThat(a.type()).isEqualTo(AlertType.REPO_INFO_FAILED);
            assertThat(a.message()).contains("대상 1개");
        });
        assertThat(rows()).containsExactly(expected("octo/other", TODAY, 777));
    }

    @Test
    void 아카이브_레포가_없고_그_밖의_대상이_모두_실패하면_알림이_없다() {
        listed(run(TODAY.minusDays(1)), TrendingPeriod.DAILY, true, 1, "octo/other");
        client.failAll = true;

        assertThat(refresher.refresh()).contains(new RepoInfoRefresher.Summary(0, 0, 0, 0));

        assertThat(client.calls).hasSize(2);
        assertThat(rows()).isEmpty();
        assertThat(alerts.sent).isEmpty();
    }

    @Test
    void 하루_기록_저장이_예외여도_레포_정보와_이미지와_집계와_다른_레포의_기록은_그대로다() {
        archived("octo/cat");
        archived("octo/dog");
        DailyRun yesterday = run(TODAY.minusDays(1));
        listed(yesterday, TrendingPeriod.DAILY, true, 1, "octo/bad");
        listed(yesterday, TrendingPeriod.WEEKLY, true, 1, "octo/good");
        String image = "https://repository-images.githubusercontent.com/1/aaa";
        client.customImages.put("octo/cat", image);
        failSaveOf("octo/cat");
        failSaveOf("octo/bad");

        assertThat(refresher.refresh()).contains(new RepoInfoRefresher.Summary(2, 2, 0, 0));

        assertThat(reload("octo/cat").getStars()).isEqualTo(777);
        assertThat(reload("octo/cat").getInfoDate()).isEqualTo(TODAY);
        assertThat(images.calls).containsExactly(image);
        assertThat(rows()).extracting(Row::fullName).containsExactly("octo/dog", "octo/good");
        assertThat(alerts.sent).isEmpty();
    }

    @Test
    void 그_밖의_대상_조회가_예외여도_아카이브_레포_갱신_결과를_돌려준다() {
        archived("octo/cat");
        doThrow(new DataAccessResourceFailureException("테스트: 조회 실패"))
                .when(entries)
                .findReposListedSince(any());

        assertThat(refresher.refresh()).contains(new RepoInfoRefresher.Summary(1, 1, 0, 0));

        assertThat(rows()).containsExactly(expected("octo/cat", TODAY, 777));
        assertThat(alerts.sent).isEmpty();
    }

    @Test
    void 이슈_수를_못_읽은_레포는_정보만_갱신되고_행이_없으며_푸시_시각이_없으면_행의_pushed_at이_비어_있다() {
        archived("octo/noissues");
        archived("octo/empty");
        client.withoutStat.add("octo/noissues");
        client.dailyStat = new FetchedDailyStat(0, 0, null);

        assertThat(refresher.refresh()).contains(new RepoInfoRefresher.Summary(2, 2, 0, 0));

        assertThat(reload("octo/noissues").getInfoDate()).isEqualTo(TODAY);
        assertThat(rows()).singleElement().satisfies(r -> {
            assertThat(r.fullName()).isEqualTo("octo/empty");
            assertThat(r.pushedAt()).isNull();
        });
    }

    @Test
    void 첫_정보_받기는_하루_기록을_쓰지_않고_그_밖의_대상도_부르지_않는다() {
        archived("octo/cat");
        listed(run(TODAY.minusDays(1)), TrendingPeriod.DAILY, true, 1, "octo/other");

        assertThat(refresher.refreshUnfetched()).contains(new RepoInfoRefresher.Summary(1, 1, 0, 0));

        assertThat(client.calls).containsExactly(List.of("ids", "octo/cat"));
        assertThat(rows()).isEmpty();
    }

    @Test
    void 그_밖의_대상을_받는_중에_인터럽트되면_저장하지_않고_CancellationException으로_끝난다() {
        archived("octo/cat");
        listed(run(TODAY.minusDays(1)), TrendingPeriod.DAILY, true, 1, "octo/other");
        client.onCall = () -> {
            if (client.calls.size() == 2) {
                Thread.currentThread().interrupt();
            }
        };

        assertThatThrownBy(() -> refresher.refresh()).isInstanceOf(CancellationException.class);

        Thread.interrupted();
        assertThat(client.calls).hasSize(2);
        assertThat(rows()).containsExactly(expected("octo/cat", TODAY, 777));
        assertThat(refresher.isRunning()).isFalse();
        assertThat(alerts.sent).isEmpty();
    }

    @Test
    void 하루_기록을_저장하다_인터럽트되면_다음_레포로_넘어가지_않고_CancellationException으로_끝난다() {
        TrendingSnapshot daily = snapshot(run(TODAY.minusDays(1)), TrendingPeriod.DAILY, true);
        entry(daily, 1, repo("octo/first", true));
        entry(daily, 2, repo("octo/second", true));
        long firstId = Objects.requireNonNull(reload("octo/first").getId());
        doAnswer(invocation -> {
                    Thread.currentThread().interrupt();
                    throw new DataAccessResourceFailureException("테스트: 저장 중 인터럽트");
                })
                .when(dailyStats)
                .save(argThat(s -> s != null && Objects.equals(s.getRepo().getId(), firstId)));

        assertThatThrownBy(() -> refresher.refresh()).isInstanceOf(CancellationException.class);

        Thread.interrupted();
        assertThat(rows()).isEmpty();
    }

    private void failSaveOf(String fullName) {
        long repoId = Objects.requireNonNull(reload(fullName).getId());
        doThrow(new DataAccessResourceFailureException("테스트: 하루 기록 저장 실패"))
                .when(dailyStats)
                .save(argThat(s -> s != null && Objects.equals(s.getRepo().getId(), repoId)));
    }

    private Row expected(String fullName, LocalDate date, int stars) {
        return new Row(
                fullName,
                date,
                date.atTime(3, 30).toInstant(ZoneOffset.ofHours(9)),
                stars,
                55,
                6,
                Instant.parse("2026-12-10T01:02:03Z"),
                "[\"topic-" + fullName + "\"]");
    }

    private List<Row> rows() {
        return jdbc.query(
                "select r.full_name, s.* from repo_daily_stat s join repository r on r.id = s.repo_id"
                        + " order by s.stat_date, r.full_name",
                (rs, i) -> {
                    OffsetDateTime pushedAt = rs.getObject("pushed_at", OffsetDateTime.class);
                    return new Row(
                            rs.getString("full_name"),
                            rs.getObject("stat_date", LocalDate.class),
                            rs.getObject("fetched_at", OffsetDateTime.class).toInstant(),
                            rs.getInt("stars"),
                            rs.getInt("forks"),
                            rs.getInt("open_issues"),
                            pushedAt == null ? null : pushedAt.toInstant(),
                            rs.getString("topics"));
                });
    }

    private Repo repo(String fullName, boolean withNodeId) {
        String[] parts = fullName.split("/", -1);
        Repo repo = new Repo(parts[0], parts[1], SENT_DAY, clock.instant());
        if (withNodeId) {
            repo.setGithubNodeId(FakeRepoInfoClient.nodeIdOf(fullName));
        }
        return repos.save(repo);
    }

    private void archived(String fullName) {
        introductions.save(new Introduction(sentRun, repo(fullName, true), 1, IntroVolume.FULL, clock.instant()));
    }

    private DailyRun run(LocalDate date) {
        return runs.save(new DailyRun(date, DailyRunStatus.SEND_MISSED, clock.instant()));
    }

    private TrendingSnapshot snapshot(DailyRun run, TrendingPeriod period, boolean success) {
        return snapshots.save(new TrendingSnapshot(run, period, success, 25, clock.instant()));
    }

    private void entry(TrendingSnapshot snapshot, int rank, Repo repo) {
        entries.save(new TrendingEntry(snapshot, repo, rank, null, null, 100, 10));
    }

    private void listed(DailyRun run, TrendingPeriod period, boolean success, int rank, String fullName) {
        entry(snapshot(run, period, success), rank, repo(fullName, true));
    }

    private Repo reload(String fullName) {
        return repos.findByFullName(fullName).orElseThrow();
    }
}
