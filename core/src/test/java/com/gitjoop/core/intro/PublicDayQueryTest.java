package com.gitjoop.core.intro;

import static org.assertj.core.api.Assertions.assertThat;

import com.gitjoop.core.repo.Repo;
import com.gitjoop.core.repo.RepoRepository;
import com.gitjoop.core.run.DailyRun;
import com.gitjoop.core.run.DailyRunRepository;
import com.gitjoop.core.run.DailyRunStatus;
import com.gitjoop.core.testsupport.PostgresContainerConfiguration;
import com.gitjoop.core.trending.TrendingEntry;
import com.gitjoop.core.trending.TrendingEntryRepository;
import com.gitjoop.core.trending.TrendingPeriod;
import com.gitjoop.core.trending.TrendingSnapshot;
import jakarta.persistence.EntityManager;
import java.time.Instant;
import java.time.LocalDate;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.context.annotation.Import;

/**
 * BE-027: 웹 조회가 옮겨 간 리포지토리 메서드. 이름에 {@code Public}이 붙은 메서드는 공개된 날({@code SENT})만 읽고,
 * 그 조건은 {@link DailyRunRepository#PUBLIC_STATUS} 한 곳에 있다.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import(PostgresContainerConfiguration.class)
class PublicDayQueryTest {

    private static final Instant NOW = Instant.parse("2026-11-29T00:00:00Z");

    @Autowired
    EntityManager em;

    @Autowired
    DailyRunRepository runs;

    @Autowired
    IntroductionRepository introductions;

    @Autowired
    TrendingEntryRepository entries;

    @Autowired
    RepoRepository repos;

    private Repo repo;
    private Repo other;

    private static LocalDate nov(int day) {
        return LocalDate.of(2026, 11, day);
    }

    /** 그날 Trending: repo가 1위(총 스타 = 날짜 × 100), other가 2위. 소개 행은 repo 하나. */
    private DailyRun day(int day, DailyRunStatus status) {
        DailyRun run = new DailyRun(nov(day), status, NOW);
        em.persist(run);
        TrendingSnapshot snapshot = new TrendingSnapshot(run, TrendingPeriod.DAILY, true, 2, NOW);
        em.persist(snapshot);
        em.persist(new TrendingEntry(snapshot, repo, 1, "d", "Go", day * 100, 1));
        em.persist(new TrendingEntry(snapshot, other, 2, "d", "Go", 1, 1));
        em.persist(new Introduction(run, repo, 1, IntroVolume.FULL, NOW));
        return run;
    }

    @BeforeEach
    void setUp() {
        repo = new Repo("acme", "turbo", nov(1), NOW);
        other = new Repo("acme", "other", nov(1), NOW);
        em.persist(repo);
        em.persist(other);
        day(20, DailyRunStatus.SENT);
        day(21, DailyRunStatus.SEND_MISSED);
        day(22, DailyRunStatus.SENT);
        day(23, DailyRunStatus.ANALYZING);
        em.flush();
        em.clear();
    }

    @Test
    void 공개_조건은_SENT다() {
        assertThat(DailyRunRepository.PUBLIC_STATUS).isEqualTo(DailyRunStatus.SENT);
    }

    @Test
    void 가장_최근_공개된_날과_그날이_공개됐는지() {
        assertThat(runs.findLatestPublic())
                .get()
                .extracting(DailyRun::getRunDate)
                .isEqualTo(nov(22));
        assertThat(runs.findPublicByRunDate(nov(20))).isPresent();
        assertThat(runs.findPublicByRunDate(nov(21))).isEmpty();
        assertThat(runs.findPublicByRunDate(nov(23))).isEmpty();
        assertThat(introductions.findPublicDaySummaries(nov(1), nov(30)))
                .extracting(PublicDaySummary::runDate)
                .containsExactly(nov(22), nov(20));
    }

    @Test
    void 레포의_공개된_소개_이력은_최신순이다() {
        Repo found = repos.findByFullName("acme/turbo").orElseThrow();
        assertThat(introductions.findPublicByRepo(found))
                .extracting(i -> i.getRun().getRunDate())
                .containsExactly(nov(22), nov(20));
    }

    @Test
    void 그날_소개_행과_Trending_행() {
        DailyRun run = runs.findByRunDate(nov(20)).orElseThrow();
        Repo found = repos.findByFullName("acme/turbo").orElseThrow();
        Repo second = repos.findByFullName("acme/other").orElseThrow();

        assertThat(introductions.findByRunOrderByRankAsc(run))
                .singleElement()
                .satisfies(i -> assertThat(i.getRepo().getFullName()).isEqualTo("acme/turbo"));
        assertThat(introductions.findOfRunForRepo(run, found)).hasSize(1);
        assertThat(introductions.findOfRunForRepo(run, second)).isEmpty();
        assertThat(entries.findOfRun(run)).hasSize(2);
        assertThat(entries.findOfRunForRepo(run, second))
                .singleElement()
                .extracting(TrendingEntry::getRank)
                .isEqualTo(2);
        assertThat(entries.findFirstRankFullName(run)).contains("acme/turbo");
    }

    @Test
    void 이름은_대소문자를_가리지_않고_똑같은_이름을_먼저_고른다() {
        em.persist(new Repo("Acme", "Turbo", nov(2), NOW));
        em.flush();
        assertThat(repos.findBestByFullNameIgnoreCase("ACME/TURBO"))
                .get()
                .extracting(Repo::getFullName)
                .isEqualTo("Acme/Turbo"); // 나중에 만든 행
        assertThat(repos.findBestByFullNameIgnoreCase("acme/turbo"))
                .get()
                .extracting(Repo::getFullName)
                .isEqualTo("acme/turbo"); // 똑같은 이름
        assertThat(repos.findBestByFullNameIgnoreCase("acme/none")).isEmpty();
    }

    @Test
    void 아카이브_목록_집계는_1위_소개_행이_여럿이면_id가_가장_작은_행을_쓴다() {
        Repo first = repos.findByFullName("acme/turbo").orElseThrow();
        Repo second = repos.findByFullName("acme/other").orElseThrow();
        DailyRun run = new DailyRun(nov(25), DailyRunStatus.SENT, NOW);
        em.persist(run);
        Introduction earlier = new Introduction(run, first, 1, IntroVolume.FULL, NOW);
        earlier.recordAnalysis("먼저 넣은 hook", null, "한 줄", "쉬운 설명", null, "[]", "자세히", NOW);
        em.persist(earlier);
        Introduction later = new Introduction(run, second, 1, IntroVolume.SHORT, NOW);
        later.recordAnalysis("나중에 넣은 hook", null, "한 줄", "쉬운 설명", null, "[]", "자세히", NOW);
        em.persist(later);
        em.flush();
        em.clear();

        assertThat(earlier.getId()).isLessThan(later.getId());
        assertThat(introductions.findPublicDaySummaries(nov(1), nov(30)))
                .filteredOn(summary -> summary.runDate().equals(nov(25)))
                .singleElement()
                .satisfies(summary -> {
                    assertThat(summary.introCount()).isEqualTo(2);
                    assertThat(summary.topNewFullName()).isEqualTo("acme/turbo");
                    assertThat(summary.topNewHook()).isEqualTo("먼저 넣은 hook");
                    assertThat(summary.topNewEffectiveVolume()).isEqualTo(IntroVolume.FULL);
                });
    }

    /** BE-142 */
    @Test
    void 공개된_날짜만_최신순으로_읽는다() {
        assertThat(runs.findPublicDatesNewestFirst()).containsExactly(nov(22), nov(20));
    }

    /** BE-142 */
    @Test
    void 아카이브_목록_집계는_양_끝을_포함한_범위의_공개된_날만_읽는다() {
        assertThat(introductions.findPublicDaySummaries(nov(20), nov(22)))
                .extracting(PublicDaySummary::runDate)
                .containsExactly(nov(22), nov(20));
        assertThat(introductions.findPublicDaySummaries(nov(21), nov(23)))
                .extracting(PublicDaySummary::runDate)
                .containsExactly(nov(22));
        assertThat(introductions.findPublicDaySummaries(nov(23), nov(30))).isEmpty();
    }
}
