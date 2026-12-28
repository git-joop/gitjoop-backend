package com.gitjoop.core.trending;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

import com.gitjoop.core.archive.RepoArchiveRepository;
import com.gitjoop.core.archive.RepoPageRepository;
import com.gitjoop.core.intro.IntroVolume;
import com.gitjoop.core.intro.Introduction;
import com.gitjoop.core.intro.IntroductionRepository;
import com.gitjoop.core.intro.PublicDaySummary;
import com.gitjoop.core.repo.Repo;
import com.gitjoop.core.run.DailyRun;
import com.gitjoop.core.run.DailyRunStatus;
import com.gitjoop.core.testsupport.DatabaseCleaner;
import com.gitjoop.core.testsupport.PostgresContainerConfiguration;
import jakarta.persistence.EntityManager;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Objects;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * BE-111 수용 기준: 주간 목록의 1위·순위·값이 daily와 달라도 Trending을 읽는 조회는 모두 daily 값만 돌려준다.
 *
 * <p>DAY에는 daily(1위 alpha, 2위 beta)와 주간(1위 beta, 2위 alpha, 3위 gamma)이 함께 있고,
 * 그다음 날 LATER에는 주간(1위 gamma, 2위 alpha)만 있다. 주간 행은 daily보다 나중에 저장해 id가 더 크다.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import(PostgresContainerConfiguration.class)
class DailyOnlyQueryTest {

    private static final Instant NOW = Instant.parse("2026-12-25T00:00:00Z");
    private static final LocalDate DAY = LocalDate.of(2026, 12, 23);
    private static final LocalDate LATER = DAY.plusDays(1);

    @Autowired
    EntityManager em;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    TrendingSnapshotRepository snapshots;

    @Autowired
    TrendingEntryRepository entries;

    @Autowired
    IntroductionRepository introductions;

    @Autowired
    RepoPageRepository repoPages;

    @Autowired
    RepoArchiveRepository repoArchive;

    private DailyRun day;
    private DailyRun later;
    private TrendingSnapshot daily;
    private Repo alpha;
    private Repo beta;
    private Repo gamma;

    @BeforeEach
    void setUp() {
        new DatabaseCleaner(jdbc).clean();
        alpha = repo("alpha");
        beta = repo("beta");
        gamma = repo("gamma");
        day = run(DAY);
        later = run(LATER);
        daily = snapshot(day, TrendingPeriod.DAILY);
        entry(daily, alpha, 1, "Java", 1_000, 10);
        entry(daily, beta, 2, "Java", 2_000, 20);
        TrendingSnapshot weekly = snapshot(day, TrendingPeriod.WEEKLY);
        entry(weekly, beta, 1, "Rust", 9_002, 902);
        entry(weekly, alpha, 2, "Rust", 9_001, 901);
        entry(weekly, gamma, 3, "Rust", 9_003, 903);
        TrendingSnapshot laterWeekly = snapshot(later, TrendingPeriod.WEEKLY);
        entry(laterWeekly, gamma, 1, "Rust", 9_103, 913);
        entry(laterWeekly, alpha, 2, "Rust", 9_101, 911);
        em.persist(new Introduction(day, alpha, 1, IntroVolume.FULL, NOW));
        em.flush();
        em.clear();
    }

    private Repo repo(String name) {
        Repo repo = new Repo("acme", name, DAY, NOW);
        em.persist(repo);
        return repo;
    }

    private DailyRun run(LocalDate date) {
        DailyRun run = new DailyRun(date, DailyRunStatus.SENT, NOW);
        em.persist(run);
        return run;
    }

    private TrendingSnapshot snapshot(DailyRun run, TrendingPeriod period) {
        TrendingSnapshot snapshot = new TrendingSnapshot(run, period, true, 25, NOW);
        em.persist(snapshot);
        return snapshot;
    }

    private void entry(TrendingSnapshot snapshot, Repo repo, int rank, String language, int total, int stars) {
        em.persist(new TrendingEntry(snapshot, repo, rank, language + " 설명", language, total, stars));
        em.flush();
    }

    private static long id(Repo repo) {
        return Objects.requireNonNull(repo.getId());
    }

    @Test
    void findByRun() {
        assertThat(snapshots.findByRun(day))
                .hasValueSatisfying(s -> assertThat(s.getId()).isEqualTo(daily.getId()));
        assertThat(snapshots.findByRun(later)).isEmpty();
    }

    @Test
    void findByRunIdIn() {
        assertThat(snapshots.findByRunIdIn(
                        List.of(Objects.requireNonNull(day.getId()), Objects.requireNonNull(later.getId()))))
                .extracting(TrendingSnapshot::getId)
                .containsExactly(daily.getId());
    }

    @Test
    void findLatestSuccessBefore() {
        assertThat(snapshots.findLatestSuccessBefore(LATER.plusDays(1)))
                .hasValueSatisfying(s -> assertThat(s.getId()).isEqualTo(daily.getId()));
    }

    @Test
    void findOfRun() {
        assertThat(entries.findOfRun(day))
                .extracting(TrendingEntry::getTodayStars)
                .containsExactlyInAnyOrder(10, 20);
        assertThat(entries.findOfRun(later)).isEmpty();
    }

    @Test
    void findOfRunForRepo() {
        assertThat(entries.findOfRunForRepo(day, alpha))
                .extracting(TrendingEntry::getTodayStars)
                .containsExactly(10);
        assertThat(entries.findOfRunForRepo(day, gamma)).isEmpty();
    }

    @Test
    void findRankedDaysBefore() {
        assertThat(entries.findRankedDaysBefore(List.of(id(alpha), id(beta), id(gamma)), LATER.plusDays(1), 10))
                .containsExactlyInAnyOrder(new RankedDay(id(alpha), DAY), new RankedDay(id(beta), DAY));
    }

    @Test
    void findFirstRankFullName() {
        assertThat(entries.findFirstRankFullName(day)).contains("acme/alpha");
        assertThat(entries.findFirstRankFullName(later)).isEmpty();
    }

    @Test
    void findPublicDaySummaries() {
        assertThat(introductions.findPublicDaySummaries(DAY, LATER))
                .extracting(PublicDaySummary::runDate, PublicDaySummary::trendingFirstFullName)
                .containsExactly(tuple(LATER, null), tuple(DAY, "acme/alpha"));
    }

    @Test
    void findLastPublicEntry() {
        assertThat(repoPages.findLastPublicEntry(id(alpha))).hasValueSatisfying(e -> {
            assertThat(e.getRunDate()).isEqualTo(DAY);
            assertThat(e.getTotalStars()).isEqualTo(1_000);
            assertThat(e.getLanguage()).isEqualTo("Java");
        });
        assertThat(repoPages.findLastPublicEntry(id(gamma))).isEmpty();
    }

    @Test
    void findSimilar() {
        assertThat(repoPages.findSimilar(id(beta), "NONE", new String[0], "Java"))
                .extracting(RepoPageRepository.SimilarRepo::getFullName)
                .containsExactly("acme/alpha");
        assertThat(repoPages.findSimilar(id(beta), "NONE", new String[0], "Rust"))
                .isEmpty();
    }

    @Test
    void findArchiveEntries() {
        assertThat(repoArchive.findArchiveEntries(new String[0]))
                .singleElement()
                .satisfies(e -> {
                    assertThat(e.getFullName()).isEqualTo("acme/alpha");
                    assertThat(e.getStars()).isEqualTo(1_000);
                    assertThat(e.getLanguage()).isEqualTo("Java");
                });
    }

    @Test
    void findArchiveDetails() {
        assertThat(repoArchive.findArchiveDetails(List.of(id(alpha))))
                .singleElement()
                .satisfies(d -> {
                    assertThat(d.getStars()).isEqualTo(1_000);
                    assertThat(d.getLanguage()).isEqualTo("Java");
                    assertThat(d.getGithubDescription()).isEqualTo("Java 설명");
                });
    }
}
