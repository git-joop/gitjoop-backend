package com.gitjoop.core.describe;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.gitjoop.core.intro.DetailDoc;
import com.gitjoop.core.intro.IntroVolume;
import com.gitjoop.core.repo.Repo;
import com.gitjoop.core.repo.RepoDetailSnapshot;
import com.gitjoop.core.run.DailyRun;
import com.gitjoop.core.run.DailyRunStatus;
import com.gitjoop.core.testsupport.DatabaseCleaner;
import com.gitjoop.core.testsupport.IntroductionBuilder;
import com.gitjoop.core.testsupport.PostgresContainerConfiguration;
import jakarta.persistence.EntityManager;
import java.math.BigDecimal;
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

/** BE-069: repo_description·repo_description_call 표(02-architecture.md §4.1)와 하루 AI 비용(§4.2). */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import(PostgresContainerConfiguration.class)
@TestPropertySource(properties = "spring.jpa.hibernate.ddl-auto=validate")
class RepoDescriptionRepositoryTest {

    static final Instant NOW = Instant.parse("2026-12-11T23:30:00Z");
    static final LocalDate DAY = LocalDate.of(2026, 12, 12);

    static final RepoDescriptionContent CONTENT = new RepoDescriptionContent(
            "한 문장",
            List.of("a", "b"),
            DescriptionCategory.AI_LLM,
            List.of("무엇"),
            new DescriptionHow(List.of("어떻게"), List.of(new DetailDoc.FlowStep("하나", "첫"))),
            List.of("누구"),
            "바뀌었어요");

    @Autowired
    EntityManager em;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    RepoDescriptionRepository descriptions;

    @Autowired
    RepoDescriptionCallRepository calls;

    Repo repo;
    DailyRun run;
    RepoDetailSnapshot snapshot;

    @BeforeEach
    void setUp() {
        new DatabaseCleaner(jdbc).clean();
        repo = new Repo("octo", "cat", DAY, NOW);
        em.persist(repo);
        run = new DailyRun(DAY, DailyRunStatus.SENT, NOW);
        em.persist(run);
        snapshot = new RepoDetailSnapshot(repo, run, true, NOW);
        em.persist(snapshot);
        em.flush();
    }

    @Test
    void 판의_칸이_모두_저장되고_다시_읽힌다() {
        RepoDescription saved = descriptions.saveAndFlush(
                new RepoDescription(repoId(), DescriptionKind.NEW, DAY, CONTENT, snapshotId(), NOW));
        em.clear();

        RepoDescription row = descriptions.findCurrent(repoId()).orElseThrow();
        assertThat(row.getId()).isEqualTo(saved.getId());
        assertThat(row.content()).isEqualTo(CONTENT);
        assertThat(row.getKind()).isEqualTo(DescriptionKind.NEW);
        assertThat(row.getSourceSnapshotId()).isEqualTo(snapshotId());
        assertThat(jdbc.queryForObject("select how::text from repo_description", String.class))
                .contains("\"paragraphs\"")
                .contains("\"flow\"");
    }

    @Test
    void 레포마다_현재_판은_하나뿐이다() {
        descriptions.saveAndFlush(new RepoDescription(repoId(), DescriptionKind.NEW, DAY, CONTENT, snapshotId(), NOW));

        assertThatThrownBy(() -> descriptions.saveAndFlush(
                        new RepoDescription(repoId(), DescriptionKind.ADMIN, DAY, CONTENT, snapshotId(), NOW)))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void 하루_AI_비용은_그날_소개_비용과_그날_레포_설명_호출_비용의_합이다() {
        IntroductionBuilder.introduction(run, repo, 1, IntroVolume.FULL, NOW)
                .costUsd(new BigDecimal("1.5"))
                .save(em);
        call(DAY, "0.25");
        call(DAY, "0.25");
        call(DAY.minusDays(1), "9");
        em.flush();

        assertThat(calls.dailyAiCost(DAY)).isEqualByComparingTo("2.0");
        assertThat(calls.dailyAiCost(DAY.minusDays(1)))
                .as("daily_run 행이 없어도 레포 설명 비용만으로 센다")
                .isEqualByComparingTo("9");
        assertThat(calls.dailyAiCost(DAY.plusDays(1))).isEqualByComparingTo("0");
    }

    /** BE-152: 비용을 모르는 호출(한도로 미룸 등)만 있는 날도 하루 AI 비용은 0이다. */
    @Test
    void 레포_설명_호출의_비용이_모두_없는_날의_하루_AI_비용은_0이다() {
        for (int n = 0; n < 2; n++) {
            em.persist(new RepoDescriptionCall(
                    repoId(), DescriptionCallKind.NEW, DAY, DescriptionCallStatus.SKIPPED_COST, null, NOW));
        }
        em.flush();

        assertThat(calls.dailyAiCost(DAY)).isEqualByComparingTo("0");
    }

    void call(LocalDate date, String cost) {
        RepoDescriptionCall row = new RepoDescriptionCall(
                repoId(), DescriptionCallKind.NEW, date, DescriptionCallStatus.OK, snapshotId(), NOW);
        row.recordResponse("m", 1, 1, new BigDecimal(cost), "{}");
        em.persist(row);
    }

    long repoId() {
        return Objects.requireNonNull(repo.getId());
    }

    long snapshotId() {
        return Objects.requireNonNull(snapshot.getId());
    }
}
