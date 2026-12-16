package com.gitjoop.core.repo;

import static org.assertj.core.api.Assertions.assertThat;

import com.gitjoop.core.intro.EntryKind;
import com.gitjoop.core.intro.IntroVolume;
import com.gitjoop.core.intro.Introduction;
import com.gitjoop.core.intro.IntroductionRepository;
import com.gitjoop.core.run.DailyRun;
import com.gitjoop.core.run.DailyRunRepository;
import com.gitjoop.core.run.DailyRunStatus;
import com.gitjoop.core.testsupport.DatabaseCleaner;
import com.gitjoop.core.testsupport.PostgresContainerConfiguration;
import jakarta.persistence.EntityManager;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.TestPropertySource;

/** BE-067: repository의 레포 정보 칸(02-architecture.md §4.1)과 아카이브 레포 조회. */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import(PostgresContainerConfiguration.class)
@TestPropertySource(properties = "spring.jpa.hibernate.ddl-auto=validate")
class RepoInfoColumnsTest {

    private static final Instant NOW = Instant.parse("2026-12-11T18:30:00Z");
    private static final LocalDate DAY = LocalDate.of(2026, 12, 12);

    @Autowired
    EntityManager em;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    RepoRepository repos;

    @Autowired
    DailyRunRepository runs;

    @Autowired
    IntroductionRepository introductions;

    @BeforeEach
    void clean() {
        new DatabaseCleaner(jdbc).clean();
    }

    @Test
    void 새_레포는_정보_칸이_비어_있고_실패_횟수는_0이다() {
        repos.saveAndFlush(new Repo("octo", "cat", DAY, NOW));
        em.clear();

        Repo read = repos.findByFullName("octo/cat").orElseThrow();
        assertThat(read.getGithubNodeId()).isNull();
        assertThat(read.getStars()).isNull();
        assertThat(read.getTopics()).isEmpty();
        assertThat(read.getInfoDate()).isNull();
        assertThat(read.getInfoFailStreak()).isZero();
    }

    @Test
    void 받은_정보를_저장하면_토픽은_jsonb_문자열_배열로_남고_그대로_읽힌다() {
        Repo repo = new Repo("octo", "cat", DAY, NOW);
        repo.setGithubNodeId("R_kgDOabc");
        repo.markInfoMissing();
        repo.updateInfo(new RepoInfo(1234, "MIT", "MIT License", List.of("cli", "go"), "Go", "A cat"), DAY);
        repos.saveAndFlush(repo);
        em.clear();

        Repo read = repos.findByFullName("octo/cat").orElseThrow();
        assertThat(read.getGithubNodeId()).isEqualTo("R_kgDOabc");
        assertThat(read.getStars()).isEqualTo(1234);
        assertThat(read.getLicenseSpdx()).isEqualTo("MIT");
        assertThat(read.getLicenseName()).isEqualTo("MIT License");
        assertThat(read.getTopics()).containsExactly("cli", "go");
        assertThat(read.getLanguage()).isEqualTo("Go");
        assertThat(read.getGithubDescription()).isEqualTo("A cat");
        assertThat(read.getInfoDate()).isEqualTo(DAY);
        assertThat(read.getInfoFailStreak()).isZero();
        assertThat(jdbc.queryForObject(
                        "select jsonb_typeof(topics) || ':' || topics::text from repository where full_name = 'octo/cat'",
                        String.class))
                .isEqualTo("array:[\"cli\", \"go\"]");
    }

    @Test
    void 아카이브_레포는_SENT인_날에_소개가_있는_레포만이다() {
        DailyRun sent = runs.save(new DailyRun(DAY.minusDays(2), DailyRunStatus.SENT, NOW));
        DailyRun missed = runs.save(new DailyRun(DAY.minusDays(1), DailyRunStatus.SEND_MISSED, NOW));
        Repo both = repos.save(new Repo("octo", "both", DAY, NOW));
        Repo sentOnly = repos.save(new Repo("octo", "sent", DAY, NOW));
        Repo missedOnly = repos.save(new Repo("octo", "missed", DAY, NOW));
        repos.save(new Repo("octo", "never", DAY, NOW));
        introductions.save(new Introduction(sent, both, 1, IntroVolume.FULL, NOW));
        introductions.save(new Introduction(missed, both, 1, IntroVolume.FULL, NOW));
        introductions.save(new Introduction(sent, sentOnly, 2, IntroVolume.FULL, NOW));
        introductions.save(new Introduction(missed, missedOnly, 2, IntroVolume.FULL, NOW));
        em.flush();

        assertThat(introductions.findArchivedRepos())
                .extracting(Repo::getFullName)
                .containsExactly("octo/both", "octo/sent");
    }

    /** BE-096: 아카이브 레포는 공개된 날의 새로 들어온 레포 행(FIRST·RETURNED)이 있는 레포다(02 §2.7). */
    @Test
    void 아카이브_레포는_공개된_날_STAYING_행만_있으면_들지_않고_FIRST나_RETURNED_행이_있으면_든다() {
        DailyRun sent = runs.save(new DailyRun(DAY.minusDays(2), DailyRunStatus.SENT, NOW));
        Repo first = repos.save(new Repo("octo", "first", DAY, NOW));
        Repo returned = repos.save(new Repo("octo", "returned", DAY, NOW));
        Repo staying = repos.save(new Repo("octo", "staying", DAY, NOW));
        introductions.save(new Introduction(sent, first, 1, IntroVolume.FULL, NOW));
        Introduction back = new Introduction(sent, returned, 2, IntroVolume.RETURN, NOW);
        back.recordEntry(EntryKind.RETURNED, DAY.minusDays(2), 1, DAY.minusDays(10));
        introductions.save(back);
        Introduction stay = new Introduction(sent, staying, 3, IntroVolume.LINE, NOW);
        stay.recordEntry(EntryKind.STAYING, DAY.minusDays(5), null, null);
        introductions.save(stay);
        em.flush();

        assertThat(introductions.findArchivedRepos())
                .extracting(Repo::getFullName)
                .containsExactly("octo/first", "octo/returned");
    }
}
