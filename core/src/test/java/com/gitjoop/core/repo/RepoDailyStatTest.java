package com.gitjoop.core.repo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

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
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.TestPropertySource;

/** BE-112: repo_daily_stat 표(02-architecture.md §4.1). */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import(PostgresContainerConfiguration.class)
@TestPropertySource(properties = "spring.jpa.hibernate.ddl-auto=validate")
class RepoDailyStatTest {

    private static final Instant NOW = Instant.parse("2026-12-11T18:30:00Z");
    private static final Instant PUSHED = Instant.parse("2026-12-10T01:02:03Z");
    private static final LocalDate DAY = LocalDate.of(2026, 12, 12);

    @Autowired
    EntityManager em;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    RepoRepository repos;

    @Autowired
    RepoDailyStatRepository dailyStats;

    private Repo repo;

    @BeforeEach
    void setUp() {
        new DatabaseCleaner(jdbc).clean();
        repo = repos.save(new Repo("octo", "cat", DAY, NOW));
    }

    @Test
    void 저장한_값이_그대로_읽히고_토픽은_jsonb_배열로_남는다() {
        Long id = dailyStats
                .saveAndFlush(new RepoDailyStat(repo, DAY, NOW, 10, 2, 3, PUSHED, List.of("cli", "go")))
                .getId();
        em.clear();

        RepoDailyStat read = dailyStats.findById(Objects.requireNonNull(id)).orElseThrow();
        assertThat(read.getRepo().getId()).isEqualTo(repo.getId());
        assertThat(read.getStatDate()).isEqualTo(DAY);
        assertThat(read.getFetchedAt()).isEqualTo(NOW);
        assertThat(read.getStars()).isEqualTo(10);
        assertThat(read.getForks()).isEqualTo(2);
        assertThat(read.getOpenIssues()).isEqualTo(3);
        assertThat(read.getPushedAt()).isEqualTo(PUSHED);
        assertThat(read.getTopics()).containsExactly("cli", "go");
        assertThat(topicsJson()).isEqualTo("[\"cli\", \"go\"]");
    }

    @Test
    void 푸시_시각은_비어_있을_수_있고_토픽이_없으면_빈_배열이다() {
        dailyStats.saveAndFlush(new RepoDailyStat(repo, DAY, NOW, 0, 0, 0, null, List.of()));

        assertThat(topicsJson()).isEqualTo("[]");
        assertThat(jdbc.queryForObject("select pushed_at is null from repo_daily_stat", Boolean.class))
                .isTrue();
    }

    @Test
    void 같은_레포의_같은_날_행은_하나뿐이다() {
        dailyStats.saveAndFlush(new RepoDailyStat(repo, DAY, NOW, 1, 1, 1, PUSHED, List.of()));
        dailyStats.saveAndFlush(new RepoDailyStat(repo, DAY.plusDays(1), NOW, 1, 1, 1, PUSHED, List.of()));

        assertThatThrownBy(() -> dailyStats.saveAndFlush(new RepoDailyStat(repo, DAY, NOW, 2, 2, 2, PUSHED, List.of())))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    private String topicsJson() {
        return jdbc.queryForObject("select topics::text from repo_daily_stat", String.class);
    }
}
