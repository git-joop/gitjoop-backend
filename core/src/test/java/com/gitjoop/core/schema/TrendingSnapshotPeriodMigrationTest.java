package com.gitjoop.core.schema;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.gitjoop.core.testsupport.PostgresContainerConfiguration;
import javax.sql.DataSource;
import org.flywaydb.core.Flyway;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** BE-111 수용 기준: 있던 스냅샷은 모두 {@code DAILY}가 되고, 하루에 목록 종류마다 1행만 둘 수 있다. */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import(PostgresContainerConfiguration.class)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class TrendingSnapshotPeriodMigrationTest {

    private static final String SCHEMA = "be111_period_migration";
    private static final String BEFORE_PERIOD = "2026.12.21.1504";

    @Autowired
    DataSource dataSource;

    @Autowired
    JdbcTemplate jdbc;

    @AfterEach
    void dropSchema() {
        jdbc.execute("drop schema if exists " + SCHEMA + " cascade");
    }

    @Test
    void 있던_행은_모두_DAILY이고_같은_날_WEEKLY_1행을_더_둘_수_있다() {
        flyway(BEFORE_PERIOD).migrate();
        for (int id = 1; id <= 2; id++) {
            jdbc.update(
                    "insert into " + SCHEMA + ".daily_run (id, run_date, status, created_at, updated_at)"
                            + " values (?, date '2026-12-20' + ?, 'SENT', now(), now())",
                    id,
                    id);
            jdbc.update(
                    "insert into " + SCHEMA + ".trending_snapshot (run_id, success, entry_count, collected_at)"
                            + " values (?, ?, 0, now())",
                    id,
                    id == 1);
        }

        flyway(null).migrate();

        assertThat(jdbc.queryForList("select period from " + SCHEMA + ".trending_snapshot", String.class))
                .containsExactly("DAILY", "DAILY");
        insert("WEEKLY");
        assertThatThrownBy(() -> insert("WEEKLY")).isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> insert("DAILY")).isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> insert("MONTHLY")).isInstanceOf(DataIntegrityViolationException.class);
    }

    private void insert(String period) {
        jdbc.update(
                "insert into " + SCHEMA + ".trending_snapshot (run_id, period, success, entry_count, collected_at)"
                        + " values (1, ?, true, 0, now())",
                period);
    }

    private Flyway flyway(@Nullable String target) {
        var config = Flyway.configure()
                .dataSource(dataSource)
                .schemas(SCHEMA)
                .defaultSchema(SCHEMA)
                .createSchemas(true)
                .locations("classpath:db/migration");
        if (target != null) {
            config.target(target);
        }
        return config.load();
    }
}
