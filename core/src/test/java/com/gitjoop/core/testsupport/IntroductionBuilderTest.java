package com.gitjoop.core.testsupport;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.gitjoop.core.intro.AnalysisStatus;
import com.gitjoop.core.intro.IntroVolume;
import com.gitjoop.core.intro.Introduction;
import com.gitjoop.core.intro.ShortReason;
import com.gitjoop.core.repo.Repo;
import com.gitjoop.core.run.DailyRun;
import com.gitjoop.core.run.DailyRunStatus;
import jakarta.persistence.EntityManager;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.TestPropertySource;

/** 테스트 준비용 소개 행 빌더 (BE-086): 운영 메서드와 칸 값이 DB와 엔티티 모두에 들어간다. */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import(PostgresContainerConfiguration.class)
@TestPropertySource(properties = "spring.jpa.hibernate.ddl-auto=validate")
class IntroductionBuilderTest {

    private static final Instant NOW = Instant.parse("2026-12-15T21:00:00Z");
    private static final LocalDate DAY = LocalDate.of(2026, 12, 16);

    @Autowired
    EntityManager em;

    @Autowired
    JdbcTemplate jdbc;

    DailyRun run;
    Repo repo;

    @BeforeEach
    void setUp() {
        new DatabaseCleaner(jdbc).clean();
        run = new DailyRun(DAY, DailyRunStatus.SENT, NOW);
        em.persist(run);
        repo = new Repo("octo", "cat", DAY, NOW);
        em.persist(repo);
    }

    @Test
    void 운영_메서드만_쓰면_저장하지_않은_엔티티를_만든다() {
        Introduction i = IntroductionBuilder.introduction(run, repo, 3, IntroVolume.FULL, NOW)
                .top10(true)
                .previousRank(5)
                .with(x -> x.downgradeToShort(ShortReason.AI_FAILED, AnalysisStatus.FAILED, NOW))
                .build();

        assertThat(i.getId()).isNull();
        assertThat(i.getRank()).isEqualTo(3);
        assertThat(i.isTop10()).isTrue();
        assertThat(i.getPreviousRank()).isEqualTo(5);
        assertThat(i.getPlannedVolume()).isEqualTo(IntroVolume.FULL);
        assertThat(i.getVolume()).isEqualTo(IntroVolume.SHORT);
        assertThat(i.getShortReason()).isEqualTo(ShortReason.AI_FAILED);
    }

    @Test
    void 칸_값이_있으면_build는_거절한다() {
        IntroductionBuilder builder = IntroductionBuilder.introduction(run, repo, 1, IntroVolume.FULL, NOW)
                .hook("훅");

        assertThatThrownBy(builder::build)
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("hook");
    }

    @Test
    void 칸_값은_저장_뒤_DB에_쓰고_엔티티도_그_값이다() {
        Introduction i = IntroductionBuilder.introduction(run, repo, 1, IntroVolume.FULL, NOW)
                .top10(true)
                .finalVolume(IntroVolume.LINE)
                .analysisStatus(AnalysisStatus.DONE)
                .hook("훅")
                .reason("이유")
                .detail("이전 줄글")
                .costUsd(new BigDecimal("1.5"))
                .analyzedAt(NOW)
                .save(em);

        assertThat(i.getId()).isNotNull();
        assertThat(i.isTop10()).isTrue();
        assertThat(i.getFinalVolume()).isEqualTo(IntroVolume.LINE);
        assertThat(i.getAnalysisStatus()).isEqualTo(AnalysisStatus.DONE);
        assertThat(i.getHook()).isEqualTo("훅");
        assertThat(i.getOneLiner()).isNull();
        assertThat(i.getDetail()).isEqualTo("이전 줄글");
        assertThat(i.getCostUsd()).isEqualByComparingTo("1.5");
        assertThat(i.getAnalyzedAt()).isEqualTo(NOW);
        Map<String, Object> row = jdbc.queryForMap(
                "select is_top10, final_volume, hook, reason, detail from introduction where id = ?", i.getId());
        assertThat(row)
                .containsEntry("is_top10", true)
                .containsEntry("final_volume", "LINE")
                .containsEntry("hook", "훅")
                .containsEntry("reason", "이유")
                .containsEntry("detail", "이전 줄글");
    }

    @Test
    void 저장된_행의_칸을_바꾸고_null로_비울_수_있다() {
        Introduction i = IntroductionBuilder.introduction(run, repo, 1, IntroVolume.FULL, NOW)
                .with(x -> x.fixFinalVolume(NOW))
                .detail("자세한 분석")
                .save(em);

        IntroductionBuilder.saved(i).detail(null).finalVolume(null).reason("이유").save(em);

        assertThat(i.getDetail()).isNull();
        assertThat(i.getFinalVolume()).isNull();
        assertThat(i.getReason()).isEqualTo("이유");
        assertThat(jdbc.queryForObject("select detail from introduction where id = ?", String.class, i.getId()))
                .isNull();
    }
}
