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

/** BE-121: 상세 수집 행이 있던 DB에 레포 문서 표가 더해지고, 자리·종류 제약과 함께 지우기가 걸린다. */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import(PostgresContainerConfiguration.class)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class RepoDetailDocumentMigrationTest {

    private static final String SCHEMA = "be121_document_migration";
    private static final String BEFORE_DOCUMENT = "2026.12.25.1506";

    @Autowired
    DataSource dataSource;

    @Autowired
    JdbcTemplate jdbc;

    @AfterEach
    void dropSchema() {
        jdbc.execute("drop schema if exists " + SCHEMA + " cascade");
    }

    @Test
    void 있던_상세_수집_행은_그대로이고_문서는_자리마다_1개이며_상세_수집과_함께_지워진다() {
        flyway(BEFORE_DOCUMENT).migrate();
        jdbc.update("insert into " + SCHEMA + ".daily_run (id, run_date, status, created_at, updated_at)"
                + " values (1, date '2026-12-20', 'SENT', now(), now())");
        jdbc.update("insert into " + SCHEMA + ".repository (id, owner, name, full_name, first_seen_date, created_at)"
                + " values (1, 'octo', 'cat', 'octo/cat', date '2026-12-20', now())");
        jdbc.update("insert into " + SCHEMA + ".repo_detail_snapshot (id, repo_id, run_id, scope, success, readme,"
                + " fetched_at) values (1, 1, 1, 'FULL', true, '# cat', now())");

        flyway(null).migrate();

        assertThat(jdbc.queryForObject("select readme from " + SCHEMA + ".repo_detail_snapshot", String.class))
                .isEqualTo("# cat");
        assertThat(count()).isZero();
        insert(1, "SECURITY");
        insert(5, "EXAMPLE");
        assertThatThrownBy(() -> insert(1, "FAQ")).isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> insert(6, "FAQ")).isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> insert(2, "OTHER")).isInstanceOf(DataIntegrityViolationException.class);
        assertThat(count()).isEqualTo(2);

        jdbc.update("delete from " + SCHEMA + ".repo_detail_snapshot where id = 1");
        assertThat(count()).isZero();
    }

    private @Nullable Integer count() {
        return jdbc.queryForObject("select count(*) from " + SCHEMA + ".repo_detail_document", Integer.class);
    }

    private void insert(int position, String kind) {
        jdbc.update(
                "insert into " + SCHEMA + ".repo_detail_document (snapshot_id, position, kind, path, content)"
                        + " values (1, ?, ?, 'docs/a.md', '글')",
                position,
                kind);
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
