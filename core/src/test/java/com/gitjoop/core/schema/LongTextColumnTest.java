package com.gitjoop.core.schema;

import static org.assertj.core.api.Assertions.assertThat;

import com.gitjoop.core.repo.Release;
import com.gitjoop.core.repo.ReleaseRepository;
import com.gitjoop.core.repo.Repo;
import com.gitjoop.core.repo.RepoRepository;
import com.gitjoop.core.run.DailyRun;
import com.gitjoop.core.run.DailyRunRepository;
import com.gitjoop.core.run.DailyRunStatus;
import com.gitjoop.core.testsupport.DatabaseCleaner;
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
 * BE-019 수용 기준: 외부·AI 글이 들어가는 칸(미리보기 문구·제목, 릴리스 태그·이름·주소, 최신 릴리스 태그)은
 * 길이 제한 없이 저장되고, 다시 읽으면 값이 잘리지 않고 그대로다.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import(PostgresContainerConfiguration.class)
@TestPropertySource(properties = "spring.jpa.hibernate.ddl-auto=validate")
class LongTextColumnTest {

    private static final Instant NOW = Instant.parse("2026-11-24T20:00:00Z");
    private static final LocalDate DAY = LocalDate.of(2026, 11, 25);

    @Autowired
    EntityManager em;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    DailyRunRepository runs;

    @Autowired
    RepoRepository repos;

    @Autowired
    ReleaseRepository releases;

    /** DB 컨테이너는 다른 테스트 컨텍스트와 함께 쓰므로(TE-009) 남은 행을 비운다. 테스트 트랜잭션과 함께 되돌려진다. */
    @BeforeEach
    void clean() {
        new DatabaseCleaner(jdbc).clean();
    }

    @Test
    void 미리보기_문구와_제목이_1000자인_daily_run을_저장하고_그대로_읽는다() {
        String preheader = text("훅", 1_000);
        String subject = text("제", 1_000);
        DailyRun run = new DailyRun(DAY, DailyRunStatus.READY, NOW);
        run.setPreheader(preheader);
        run.setSubject(subject);
        runs.saveAndFlush(run);
        em.clear();

        DailyRun read = runs.findByRunDate(DAY).orElseThrow();
        assertThat(read.getPreheader()).isEqualTo(preheader).hasSize(1_000);
        assertThat(read.getSubject()).isEqualTo(subject).hasSize(1_000);
    }

    @Test
    void 긴_태그_이름_주소의_release를_저장한다() {
        Repo repo = repos.saveAndFlush(new Repo("acme", "turbo-lint", DAY, NOW));
        String tag = text("t", 300);
        String name = text("n", 1_000);
        String htmlUrl = "https://github.com/acme/turbo-lint/releases/tag/" + text("u", 2_000 - 48);
        Long releaseId = releases.saveAndFlush(new Release(repo, tag, name, "notes", htmlUrl, NOW, NOW))
                .getId();
        em.clear();

        assertThat(htmlUrl).hasSize(2_000);
        Release read = releases.findById(releaseId).orElseThrow();
        assertThat(read.getTag()).isEqualTo(tag);
        assertThat(read.getName()).isEqualTo(name);
        assertThat(read.getHtmlUrl()).isEqualTo(htmlUrl);
    }

    private static String text(String unit, int length) {
        return unit.repeat(length);
    }
}
