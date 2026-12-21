package com.gitjoop.core.schema;

import static org.assertj.core.api.Assertions.assertThat;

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
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * BE-109 수용 기준: 마이그레이션 뒤 이미 있던 분류 있는 거절 행은 {@code refused = true}다 (02 §4.1, gitjoop-docs#327).
 * 따로 만든 스키마에 직전 버전까지 적용하고 행을 넣은 뒤 끝까지 적용한다.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import(PostgresContainerConfiguration.class)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class RepoDescriptionCallRefusedMigrationTest {

    private static final String SCHEMA = "be109_refused_migration";
    private static final String BEFORE_REFUSED = "2026.12.21.1340";

    @Autowired
    DataSource dataSource;

    @Autowired
    JdbcTemplate jdbc;

    @AfterEach
    void dropSchema() {
        jdbc.execute("drop schema if exists " + SCHEMA + " cascade");
    }

    @Test
    void 분류나_설명이_있던_거절_행은_refused가_참이고_나머지는_거짓이다() {
        flyway(BEFORE_REFUSED).migrate();
        jdbc.update("insert into " + SCHEMA + ".repository (id, full_name, owner, name, first_seen_date, created_at)"
                + " values (1, 'a/b', 'a', 'b', date '2026-12-20', now())");
        insertCall(1, "OK", null, null);
        insertCall(2, "FAILED", "cyber", "보안 공격 방법으로 읽힐 수 있어요");
        insertCall(3, "FAILED", "bio", null);
        insertCall(4, "FAILED", null, "설명만 있음");
        insertCall(5, "FAILED", null, null);
        insertCall(6, "SKIPPED_COST", null, null);

        flyway(null).migrate();

        assertThat(jdbc.queryForList(
                        "select id from " + SCHEMA + ".repo_description_call where refused order by id", Long.class))
                .containsExactly(2L, 3L, 4L);
        assertThat(jdbc.queryForList(
                        "select id from " + SCHEMA + ".repo_description_call where not refused order by id",
                        Long.class))
                .as("분류·설명 모두 없는 옛 행은 되살릴 수 없어 그대로 거짓")
                .containsExactly(1L, 5L, 6L);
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

    private void insertCall(long id, String status, @Nullable String category, @Nullable String explanation) {
        jdbc.update(
                "insert into " + SCHEMA + ".repo_description_call"
                        + " (id, repo_id, kind, call_date, status, refusal_category, refusal_explanation, created_at)"
                        + " values (?, 1, 'NEW', date '2026-12-20', ?, ?, ?, now())",
                id,
                status,
                category,
                explanation);
    }
}
