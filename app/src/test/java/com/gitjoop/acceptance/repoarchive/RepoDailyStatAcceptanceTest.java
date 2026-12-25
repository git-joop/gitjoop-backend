package com.gitjoop.acceptance.repoarchive;

import static org.assertj.core.api.Assertions.assertThat;

import com.gitjoop.acceptance.support.FakeRepoInfoClient.Response;
import com.gitjoop.acceptance.support.TestData;
import com.gitjoop.acceptance.support.TrendingFixtures;
import com.gitjoop.batch.collect.CollectStep;
import com.gitjoop.batch.collect.TrendingItem;
import com.gitjoop.batch.repoinfo.FetchedDailyStat;
import com.gitjoop.core.config.CoreConfiguration;
import com.gitjoop.core.run.DailyRunStatus;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * TE-032: 레포 하루 기록(F-054)을 03:30 레포 정보 갱신으로 확인한다. Trending 목록은 실제 수집 단계로 daily·weekly를 함께 저장하고,
 * 갱신은 03:30 스케줄이 부르는 {@code RepoInfoRefresher.refresh()}를 부른다.
 */
class RepoDailyStatAcceptanceTest extends RepoArchiveAcceptanceSupport {

    private static final LocalDate TODAY = LocalDate.of(2026, 11, 25);
    private static final LocalTime REFRESH_TIME = LocalTime.of(3, 30);

    /** 30일보다 훨씬 전에 소개돼, 아카이브 레포라서만 대상인 레포. */
    private static final String ARCHIVED = "arch/kept";

    private static final LocalDate ARCHIVED_ON = TODAY.minusDays(60);

    @Autowired
    private CollectStep collectStep;

    /** {@code repo_daily_stat} 1행. */
    private record Stat(
            LocalDate date,
            Instant fetchedAt,
            int stars,
            int forks,
            int openIssues,
            Instant pushedAt,
            List<String> topics) {}

    // ── 대상과 값 ─────────────────────────────────────────────

    @Test
    @DisplayName(
            "F-054: 03:30 갱신 뒤 아카이브 레포와 30일 전 daily·weekly 목록에만 있던 레포는 그날 행이 1개씩이고 값이 맞으며, 31일 전 목록에만 있던 레포는 행이 없다")
    void recordsArchivedAndRecentlyListedRepos() {
        publishDay(ARCHIVED_ON, ARCHIVED);
        List<String> daily31 = listNames("dailyold");
        List<String> weekly31 = listNames("weeklyold");
        List<String> daily30 = listNames("dailyedge");
        List<String> weekly30 = new ArrayList<>(listNames("weeklyedge"));
        collect(TODAY.minusDays(31), daily31, weekly31);
        weekly30.set(0, ARCHIVED);
        weekly30.set(1, daily30.getFirst());
        collect(TODAY.minusDays(30), daily30, weekly30);
        List<String> targets = new ArrayList<>(daily30);
        targets.addAll(weekly30.subList(2, weekly30.size()));
        targets.add(ARCHIVED);
        for (int i = 0; i < targets.size(); i++) {
            givenValues(targets.get(i), i);
        }
        daily31.forEach(repoInfo::givenRepo);
        weekly31.forEach(repoInfo::givenRepo);

        refreshOn(TODAY);

        for (int i = 0; i < targets.size(); i++) {
            assertThat(stats(targets.get(i))).as(targets.get(i)).containsExactly(expected(TODAY, i));
        }
        for (String old : concat(daily31, weekly31)) {
            assertThat(repos.findByFullName(old)).as("%s 레포 행은 있다", old).isPresent();
            assertThat(stats(old)).as("31일 전 목록에만 있던 %s", old).isEmpty();
        }
        assertThat(rowCount()).isEqualTo(targets.size());

        refreshOn(TODAY.plusDays(1));
        assertThat(stats(ARCHIVED)).as("아카이브 레포는 다음 날도 기록한다").hasSize(2);
        assertThat(rowCount()).as("하루 지나 31일 전이 된 목록의 레포는 더 기록하지 않는다").isEqualTo(targets.size() + 1);
    }

    @Test
    @DisplayName("F-054: 이틀 이어 갱신하면 레포마다 2행이고, 둘째 날 값이 달라도 첫날 행은 바뀌지 않는다")
    void secondDayAddsRowsWithoutChangingFirst() {
        List<String> daily = listNames("dailyonly");
        List<String> weekly = listNames("weeklyonly");
        publishDay(ARCHIVED_ON, ARCHIVED);
        collect(TODAY.minusDays(3), daily, weekly);
        List<String> targets = concat(List.of(ARCHIVED), daily, weekly);
        for (int i = 0; i < targets.size(); i++) {
            givenValues(targets.get(i), i);
        }
        refreshOn(TODAY);
        for (int i = 0; i < targets.size(); i++) {
            givenValues(targets.get(i), i + 500);
        }

        refreshOn(TODAY.plusDays(1));

        for (int i = 0; i < targets.size(); i++) {
            assertThat(stats(targets.get(i)))
                    .as(targets.get(i))
                    .containsExactly(expected(TODAY, i), expected(TODAY.plusDays(1), i + 500));
        }
    }

    // ── 받지 못한 레포 ──────────────────────────────────────────

    @Test
    @DisplayName("F-054: 응답이 없는 레포는 그날 행이 없고, 같은 묶음의 다른 레포는 행이 있다")
    void missingReposHaveNoRow() {
        List<String> daily = listNames("dailyonly");
        List<String> weekly = listNames("weeklyonly");
        publishDay(ARCHIVED_ON, ARCHIVED, "arch/gone");
        collect(TODAY.minusDays(3), daily, weekly);
        List<String> missing = List.of("arch/gone", daily.get(4), weekly.get(6));
        List<String> all = concat(List.of(ARCHIVED, "arch/gone"), daily, weekly);
        all.stream().filter(n -> !missing.contains(n)).forEach(repoInfo::givenRepo);

        refreshOn(TODAY);

        for (String name : all) {
            assertThat(stats(name)).as(name).hasSize(missing.contains(name) ? 0 : 1);
        }
        assertThat(operatorAlerts.sent()).as("운영자 알림").isEmpty();
    }

    @Test
    @DisplayName("F-054·F-050: 아카이브 레포는 받고 그 밖의 레포를 모두 받지 못한 날은 운영자 알림이 0통이다")
    void noAlertWhenOnlyOthersFail() {
        List<String> daily = listNames("dailyonly");
        List<String> weekly = listNames("weeklyonly");
        List<String> others = concat(daily, weekly);
        publishDay(ARCHIVED_ON, ARCHIVED);
        collect(TODAY.minusDays(3), daily, weekly);
        givenValues(ARCHIVED, 1);
        others.forEach(repoInfo::givenRepo);
        repoInfo.failBatchesWith(others);

        refreshOn(TODAY);

        assertThat(repoInfo.calls().stream()
                        .filter(c -> c.keys().stream().anyMatch(others::contains))
                        .flatMap(c -> c.keys().stream())
                        .distinct())
                .as("그 밖의 레포를 모두 물어봤다")
                .containsExactlyInAnyOrderElementsOf(others);
        assertThat(stats(ARCHIVED)).containsExactly(expected(TODAY, 1));
        assertThat(rowCount()).as("그 밖의 레포는 행이 없다").isEqualTo(1);
        assertThat(operatorAlerts.sent()).as("운영자 알림").isEmpty();
    }

    // ── 화면 ─────────────────────────────────────────────────

    @Test
    @DisplayName("F-054·F-046: 별 수가 바뀐 하루 기록이 쌓여도 아카이브가 아닌 레포는 W13(목록·검색)과 W10에 나오지 않는다")
    void statsDoNotPutReposInArchive() throws Exception {
        List<String> daily = listNames("dailyonly");
        List<String> weekly = listNames("weeklyonly");
        publishDay(ARCHIVED_ON, ARCHIVED);
        collect(TODAY.minusDays(3), daily, weekly);
        List<String> targets = concat(List.of(ARCHIVED), daily, weekly);
        for (int day = 0; day < 2; day++) {
            for (int i = 0; i < targets.size(); i++) {
                givenValues(targets.get(i), i + day * 500);
            }
            refreshOn(TODAY.plusDays(day));
        }
        for (String name : List.of(daily.getFirst(), weekly.getFirst())) {
            assertThat(stats(name))
                    .as("%s 하루 기록", name)
                    .extracting(Stat::stars)
                    .hasSize(2)
                    .doesNotHaveDuplicates();
        }

        Page archive = open("/archive");
        assertThat(archive.rowNames()).as("W13에는 아카이브 레포만").containsExactly(ARCHIVED);
        assertThat(archive.row(ARCHIVED).select(".repo-row__stars").text())
                .as("W13 아카이브 레포의 별 수는 둘째 날 값")
                .isEqualTo("1,500");
        assertThat(open("/archive?q=arch").rowNames()).containsExactly(ARCHIVED);
        assertThat(open("/repos/" + ARCHIVED).status()).isEqualTo(200);
        for (String name : List.of(daily.getFirst(), weekly.getFirst())) {
            assertThat(archive.html()).doesNotContain(name);
            assertThat(open("/archive?q=" + name).rowNames())
                    .as("W13 검색 %s", name)
                    .isEmpty();
            assertThat(open("/repos/" + name).status()).as("W10 %s", name).isEqualTo(404);
        }
    }

    // ── 준비·실행 ─────────────────────────────────────────────

    private static List<String> listNames(String owner) {
        return TrendingFixtures.items(10, owner).stream()
                .map(TrendingItem::fullName)
                .toList();
    }

    @SafeVarargs
    private static List<String> concat(List<String>... parts) {
        List<String> all = new ArrayList<>();
        for (List<String> part : parts) {
            all.addAll(part);
        }
        return List.copyOf(all);
    }

    /** 그날 05:00 실제 수집 단계로 daily·weekly 목록을 저장한다. 선별을 돌리지 않아 이 레포들은 아카이브 레포가 아니다. */
    private void collect(LocalDate date, List<String> daily, List<String> weekly) {
        clock.set(date, TestData.COLLECT_TIME);
        trending.respondWith(items(daily));
        trending.respondWeeklyWith(items(weekly));
        long runId = data.run(date, DailyRunStatus.COLLECTING).getId();
        assertThat(collectStep.run(runId)).isEqualTo(CollectStep.Result.SUCCESS);
        assertThat(jdbc.queryForList(
                        "select period from trending_snapshot where run_id = ? and success order by period",
                        String.class,
                        runId))
                .containsExactly("DAILY", "WEEKLY");
    }

    private static List<TrendingItem> items(List<String> names) {
        List<TrendingItem> items = new ArrayList<>();
        for (String name : names) {
            items.add(TrendingFixtures.item(items.size() + 1, name));
        }
        return items;
    }

    private void refreshOn(LocalDate date) {
        clock.set(date, REFRESH_TIME);
        assertThat(repoInfoRefresher.refresh()).as("%s 03:30 갱신이 돌았다", date).isPresent();
    }

    /** 이 레포의 응답을 {@code seed}마다 다른 값으로 정한다. 기대값은 {@link #expected}. */
    private void givenValues(String fullName, int seed) {
        Stat stat = expected(TODAY, seed);
        repoInfo.givenRepo(
                fullName, Response.of(fullName).withStars(stat.stars()).withTopics(stat.topics()));
        repoInfo.givenDailyStat(fullName, new FetchedDailyStat(stat.forks(), stat.openIssues(), stat.pushedAt()));
    }

    private static Stat expected(LocalDate date, int seed) {
        return new Stat(
                date,
                date.atTime(REFRESH_TIME).atZone(CoreConfiguration.ZONE).toInstant(),
                1_000 + seed,
                2_000 + seed,
                3_000 + seed,
                Instant.parse("2026-11-01T00:00:00Z").plusSeconds(seed),
                List.of("topic-" + seed, "common"));
    }

    // ── 확인 ─────────────────────────────────────────────────

    /** 그 레포의 하루 기록, 날짜순. */
    private List<Stat> stats(String fullName) {
        return jdbc.query(
                """
                select s.*, array(select jsonb_array_elements_text(s.topics)) as topic_names
                from repo_daily_stat s join repository r on r.id = s.repo_id
                where r.full_name = ? order by s.stat_date, s.id""",
                (rs, n) -> new Stat(
                        rs.getObject("stat_date", LocalDate.class),
                        rs.getTimestamp("fetched_at").toInstant(),
                        rs.getInt("stars"),
                        rs.getInt("forks"),
                        rs.getInt("open_issues"),
                        rs.getTimestamp("pushed_at").toInstant(),
                        List.of((String[]) rs.getArray("topic_names").getArray())),
                fullName);
    }

    private int rowCount() {
        return jdbc.queryForObject("select count(*) from repo_daily_stat", Integer.class);
    }
}
