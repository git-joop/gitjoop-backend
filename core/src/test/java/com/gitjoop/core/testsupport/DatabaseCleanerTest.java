package com.gitjoop.core.testsupport;

import static org.assertj.core.api.Assertions.assertThat;

import com.gitjoop.core.run.DailyRun;
import com.gitjoop.core.run.DailyRunRepository;
import com.gitjoop.core.run.DailyRunStatus;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.TestPropertySource;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** TE-010: 공용 DB 비우기. Flyway 기록만 남기고 모든 표를 비우며 ID를 1부터 다시 시작한다. */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import(PostgresContainerConfiguration.class)
@TestPropertySource(properties = "spring.jpa.hibernate.ddl-auto=validate")
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class DatabaseCleanerTest {

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    DailyRunRepository runs;

    @Test
    void Flyway가_만든_표를_flyway_schema_history만_빼고_모두_비운다() {
        DatabaseCleaner cleaner = new DatabaseCleaner(jdbc);
        List<String> all = jdbc.queryForList("""
                select table_name from information_schema.tables
                where table_schema = current_schema() and table_type = 'BASE TABLE'
                """, String.class);

        assertThat(cleaner.tables())
                .contains("daily_run", "subscriber", "delivery", "introduction", "repository")
                .doesNotContain("flyway_schema_history")
                .hasSize(all.size() - 1);

        runs.save(new DailyRun(LocalDate.of(2026, 11, 24), DailyRunStatus.COLLECTING, Instant.EPOCH));
        cleaner.clean();

        for (String table : cleaner.tables()) {
            assertThat(jdbc.queryForObject("select count(*) from \"" + table + "\"", Integer.class))
                    .as(table)
                    .isZero();
        }
        assertThat(jdbc.queryForObject("select count(*) from flyway_schema_history", Integer.class))
                .isPositive();
    }

    @Test
    void 비운_뒤_ID가_1부터_다시_시작한다() {
        DatabaseCleaner cleaner = new DatabaseCleaner(jdbc);
        cleaner.clean();
        runs.save(new DailyRun(LocalDate.of(2026, 11, 24), DailyRunStatus.COLLECTING, Instant.EPOCH));
        runs.save(new DailyRun(LocalDate.of(2026, 11, 25), DailyRunStatus.COLLECTING, Instant.EPOCH));

        cleaner.clean();

        assertThat(runs.save(new DailyRun(LocalDate.of(2026, 11, 26), DailyRunStatus.COLLECTING, Instant.EPOCH))
                        .getId())
                .isEqualTo(1L);
        cleaner.clean();
    }
}
