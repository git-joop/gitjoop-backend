package com.gitjoop.core.archive;

import static org.assertj.core.api.Assertions.assertThat;

import com.gitjoop.core.intro.EntryKind;
import com.gitjoop.core.intro.IntroVolume;
import com.gitjoop.core.repo.Repo;
import com.gitjoop.core.run.DailyRun;
import com.gitjoop.core.run.DailyRunStatus;
import com.gitjoop.core.testsupport.DatabaseCleaner;
import com.gitjoop.core.testsupport.IntroductionBuilder;
import com.gitjoop.core.testsupport.PostgresContainerConfiguration;
import com.gitjoop.core.testsupport.TestGitjoopProperties;
import com.gitjoop.core.view.SiteView;
import jakarta.persistence.EntityManager;
import java.time.Instant;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;

/** BE-154: 사이트맵 주소의 종류·순서·{@code lastmod}·공개 기준·조회 수 (02-architecture.md §6.8 표). */
@DataJpaTest(properties = "spring.jpa.properties.hibernate.generate_statistics=true")
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import({PostgresContainerConfiguration.class, SitemapQueryTest.Beans.class, SitemapQuery.class})
class SitemapQueryTest {

    private static final String BASE = TestGitjoopProperties.PUBLIC_BASE_URL_VALUE;
    private static final Instant NOW = Instant.parse("2026-12-12T00:00:00Z");
    private static final LocalDate D1 = LocalDate.of(2026, 12, 8);
    private static final LocalDate D2 = LocalDate.of(2026, 12, 9);
    private static final LocalDate D3 = LocalDate.of(2026, 12, 10);

    @TestConfiguration(proxyBeanMethods = false)
    static class Beans {
        @Bean
        SiteView siteView() {
            return new SiteView("깃줍", BASE, null, "Resend, Inc.");
        }
    }

    @Autowired
    EntityManager em;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    SitemapQuery query;

    private final Map<LocalDate, DailyRun> runs = new HashMap<>();
    private final Map<String, Repo> repos = new HashMap<>();
    private int nextRank;

    @BeforeEach
    void setUp() {
        new DatabaseCleaner(jdbc).clean();
        runs.clear();
        repos.clear();
        nextRank = 1;
    }

    private DailyRun run(LocalDate date, DailyRunStatus status) {
        return runs.computeIfAbsent(date, d -> {
            DailyRun run = new DailyRun(d, status, NOW);
            em.persist(run);
            return run;
        });
    }

    private void intro(String fullName, LocalDate date, DailyRunStatus status, EntryKind kind) {
        DailyRun run = run(date, status);
        Repo repo = repos.computeIfAbsent(fullName, n -> {
            String[] parts = n.split("/", -1);
            Repo created = new Repo(parts[0], parts[1], date, NOW);
            em.persist(created);
            return created;
        });
        IntroductionBuilder.introduction(run, repo, nextRank++, IntroVolume.FULL, NOW)
                .with(i -> {
                    if (kind == EntryKind.STAYING) {
                        i.recordEntry(kind, date.minusDays(1), null, null);
                    } else if (kind == EntryKind.RETURNED) {
                        i.recordEntry(kind, date, 1, date.minusDays(10));
                    }
                })
                .save(em);
    }

    private void first(String fullName, LocalDate date) {
        intro(fullName, date, DailyRunStatus.SENT, EntryKind.FIRST);
    }

    private List<SitemapUrl> urls() {
        em.flush();
        em.clear();
        return query.urls();
    }

    private static SitemapUrl url(String path, LocalDate lastmod) {
        return new SitemapUrl(BASE + path, lastmod);
    }

    /** 공개된 날 2개, 아카이브 레포 3개. 이름순은 대소문자를 무시하고, 다시 돌아온 날이 마지막 소개일이 된다. */
    private void twoDaysThreeRepos() {
        first("Zed/old", D1);
        first("beta/tool", D1);
        intro("beta/tool", D2, DailyRunStatus.SENT, EntryKind.RETURNED);
        first("Acme/kit", D2);
        intro("Zed/old", D2, DailyRunStatus.SENT, EntryKind.STAYING);
    }

    @Test
    void 공개된_날_2개_레포_3개면_주소_8개가_표의_순서와_lastmod로_있다() {
        twoDaysThreeRepos();

        assertThat(urls())
                .containsExactly(
                        url("/", D2),
                        url("/archive", D2),
                        url("/archive/dates", D2),
                        url("/archive/2026-12-09", D2),
                        url("/archive/2026-12-08", D1),
                        url("/repos/Acme/kit", D2),
                        url("/repos/beta/tool", D2),
                        url("/repos/Zed/old", D1))
                .allSatisfy(u -> assertThat(u.loc()).startsWith(BASE + "/"));
    }

    @ParameterizedTest
    @EnumSource(value = DailyRunStatus.class, names = "SENT", mode = EnumSource.Mode.EXCLUDE)
    void 공개되지_않은_날과_그날에만_소개된_레포와_계속_있는_레포는_없다(DailyRunStatus status) {
        twoDaysThreeRepos();
        List<SitemapUrl> before = urls();
        runs.clear();
        repos.clear();
        intro("hidden/repo", D3, status, EntryKind.FIRST);
        DailyRun sent = em.createQuery("select r from DailyRun r where r.runDate = :d", DailyRun.class)
                .setParameter("d", D2)
                .getSingleResult();
        runs.put(D2, sent);
        intro("staying/only", D2, DailyRunStatus.SENT, EntryKind.STAYING);

        assertThat(urls()).isEqualTo(before);
    }

    @Test
    void 새_소개가_없는_날이_공개되면_날짜별_소개의_lastmod만_바뀌고_그날_주소가_들어간다() {
        twoDaysThreeRepos();
        intro("Acme/kit", D3, DailyRunStatus.SENT, EntryKind.STAYING);

        assertThat(urls())
                .containsExactly(
                        url("/", D2),
                        url("/archive", D2),
                        url("/archive/dates", D3),
                        url("/archive/2026-12-10", D3),
                        url("/archive/2026-12-09", D2),
                        url("/archive/2026-12-08", D1),
                        url("/repos/Acme/kit", D2),
                        url("/repos/beta/tool", D2),
                        url("/repos/Zed/old", D1));
    }

    @Test
    void 공개된_날이_0개면_주소_3개만_있고_lastmod가_없다() {
        intro("hidden/repo", D3, DailyRunStatus.ANALYZING, EntryKind.FIRST);

        assertThat(urls()).containsExactly(url("/", null), url("/archive", null), url("/archive/dates", null));
    }

    @Test
    void 레포와_날짜_수가_늘어도_조회는_2번이다() {
        twoDaysThreeRepos();
        assertThat(statements(8)).isEqualTo(2);

        for (int n = 0; n < 40; n++) {
            first("many/repo" + n, D3.plusDays(n));
        }
        assertThat(statements(88)).isEqualTo(2);
    }

    private long statements(int expectedUrls) {
        em.flush();
        em.clear();
        Statistics stats =
                em.getEntityManagerFactory().unwrap(SessionFactory.class).getStatistics();
        stats.clear();
        assertThat(query.urls()).hasSize(expectedUrls);
        return stats.getPrepareStatementCount();
    }
}
