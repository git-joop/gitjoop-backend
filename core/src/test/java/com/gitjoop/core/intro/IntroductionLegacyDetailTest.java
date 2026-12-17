package com.gitjoop.core.intro;

import static org.assertj.core.api.Assertions.assertThat;

import com.gitjoop.core.repo.Repo;
import com.gitjoop.core.run.DailyRun;
import com.gitjoop.core.run.DailyRunStatus;
import com.gitjoop.core.testsupport.DatabaseCleaner;
import com.gitjoop.core.testsupport.IntroductionBuilder;
import com.gitjoop.core.testsupport.PostgresContainerConfiguration;
import jakarta.persistence.EntityManager;
import java.time.Instant;
import java.time.LocalDate;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.TestPropertySource;

/**
 * 분석 결과를 저장해도 이전 줄글({@code detail})은 그대로다 (BE-043). 운영 코드는 {@code detail}을 쓰지 않으므로 이전 줄글이 있는 행은
 * DB에 써서 준비한다. {@link IntroductionTest}에서 옮김 (BE-086).
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import(PostgresContainerConfiguration.class)
@TestPropertySource(properties = "spring.jpa.hibernate.ddl-auto=validate")
class IntroductionLegacyDetailTest {

    private static final Instant CREATED = Instant.parse("2026-11-25T21:00:00Z");
    private static final Instant LATER = Instant.parse("2026-11-25T22:30:00Z");

    @Autowired
    EntityManager em;

    @Autowired
    JdbcTemplate jdbc;

    @BeforeEach
    void setUp() {
        new DatabaseCleaner(jdbc).clean();
    }

    private IntroductionBuilder intro(IntroVolume planned) {
        DailyRun run = new DailyRun(LocalDate.of(2026, 11, 26), DailyRunStatus.ANALYZING, CREATED);
        em.persist(run);
        Repo repo = new Repo("octo", "cat", LocalDate.of(2026, 11, 26), CREATED);
        em.persist(repo);
        return IntroductionBuilder.introduction(run, repo, 1, planned, CREATED);
    }

    @Test
    void 분석_결과를_저장하면_DONE이고_분석_시각과_updated_at이_바뀐다() {
        Introduction i = intro(IntroVolume.FULL).detail("이전 줄글").save(em);

        i.recordAnalysis("hook", null, "한 줄", "쉬운 설명", "이유", "[\"readme\"]", "{\"version\":1,\"sections\":[]}", LATER);

        assertThat(i.getHook()).isEqualTo("hook");
        assertThat(i.getOneLiner()).isEqualTo("한 줄");
        assertThat(i.getEasyExplanation()).isEqualTo("쉬운 설명");
        assertThat(i.getReason()).isEqualTo("이유");
        assertThat(i.getEvidenceIds()).isEqualTo("[\"readme\"]");
        assertThat(i.getDetailDoc()).isEqualTo("{\"version\":1,\"sections\":[]}");
        assertThat(i.getDetail()).as("이전 줄글은 건드리지 않음 (BE-043)").isEqualTo("이전 줄글");
        assertThat(i.getAnalysisStatus()).isEqualTo(AnalysisStatus.DONE);
        assertThat(i.getAnalyzedAt()).isEqualTo(LATER);
        assertThat(i.getUpdatedAt()).isEqualTo(LATER);
        assertThat(i.getVolume()).isEqualTo(IntroVolume.FULL);
    }

    @Test
    void 다시_분석이_성공하면_전체_소개가_되고_사유와_실패_이유가_비워지며_최종_분량도_전체_소개다() {
        Introduction i = intro(IntroVolume.FULL)
                .with(x -> x.failAnalysis("호출 실패: timeout", CREATED))
                .with(x -> x.fixFinalVolume(CREATED))
                .detail("이전 줄글")
                .save(em);

        i.recordReanalysis(
                "hook", null, "한 줄", "쉬운 설명", "이유", "[\"readme\"]", "{\"version\":1,\"sections\":[]}", LATER);

        assertThat(i.getDetailDoc()).isEqualTo("{\"version\":1,\"sections\":[]}");
        assertThat(i.getDetail()).as("이전 줄글은 건드리지 않음 (BE-043)").isEqualTo("이전 줄글");
        assertThat(i.getVolume()).isEqualTo(IntroVolume.FULL);
        assertThat(i.getFinalVolume()).isEqualTo(IntroVolume.FULL);
        assertThat(i.getShortReason()).isNull();
        assertThat(i.getAiFailureReason()).isNull();
        assertThat(i.getAnalysisStatus()).isEqualTo(AnalysisStatus.DONE);
        assertThat(i.getHook()).isEqualTo("hook");
        assertThat(i.getEvidenceIds()).isEqualTo("[\"readme\"]");
        assertThat(i.getAnalyzedAt()).isEqualTo(LATER);
        assertThat(i.getUpdatedAt()).isEqualTo(LATER);
    }
}
