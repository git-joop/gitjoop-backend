package com.gitjoop.core.schema;

import static org.assertj.core.api.Assertions.assertThat;

import com.gitjoop.core.testsupport.PostgresContainerConfiguration;
import java.util.List;
import java.util.Map;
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
 * BE-137 수용 기준: 쓰지 않는 다섯 칸과 scope 제약만 없어지고, 있던 행의 수와 나머지 칸의 값은 그대로다 (02 §4.5).
 * 따로 만든 스키마에 직전 버전까지 적용하고 행을 넣은 뒤 끝까지 적용한다.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import(PostgresContainerConfiguration.class)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class DropUnusedColumnsMigrationTest {

    private static final String SCHEMA = "be137_drop_unused_columns";
    private static final String BEFORE_DROP = "2026.12.29.1032";
    private static final List<String> INTRODUCTION_DROPPED = List.of("evidence_text", "is_top10", "detail");
    private static final List<String> SNAPSHOT_DROPPED = List.of("scope", "latest_release_tag");

    @Autowired
    DataSource dataSource;

    @Autowired
    JdbcTemplate jdbc;

    @AfterEach
    void dropSchema() {
        jdbc.execute("drop schema if exists " + SCHEMA + " cascade");
    }

    @Test
    void 다섯_칸과_scope_제약만_없어지고_있던_행과_나머지_값은_그대로다() {
        flyway(BEFORE_DROP).migrate();
        insertRows();
        List<Map<String, Object>> introductions = rows("introduction");
        List<Map<String, Object>> snapshots = rows("repo_detail_snapshot");
        assertThat(introductions).hasSize(2);
        assertThat(snapshots).hasSize(2);
        assertThat(introductions.getFirst()).as("모든 칸에 값이 있는 행").doesNotContainValue(null);
        assertThat(snapshots.getFirst()).as("모든 칸에 값이 있는 행").doesNotContainValue(null);
        assertThat(introductions.getFirst()).containsKeys(INTRODUCTION_DROPPED.toArray(String[]::new));
        assertThat(snapshots.getFirst()).containsKeys(SNAPSHOT_DROPPED.toArray(String[]::new));
        assertThat(scopeConstraints()).isEqualTo(1);

        flyway(null).migrate();

        introductions.forEach(row -> row.keySet().removeAll(INTRODUCTION_DROPPED));
        snapshots.forEach(row -> row.keySet().removeAll(SNAPSHOT_DROPPED));
        assertThat(rows("introduction")).isEqualTo(introductions);
        assertThat(rows("repo_detail_snapshot")).isEqualTo(snapshots);
        assertThat(scopeConstraints()).isZero();
    }

    private void insertRows() {
        jdbc.update("insert into " + SCHEMA + ".daily_run (id, run_date, status, created_at, updated_at)"
                + " values (1, date '2026-12-28', 'SENT', now(), now())");
        jdbc.update("insert into " + SCHEMA + ".repository (id, owner, name, full_name, first_seen_date, created_at)"
                + " values (1, 'octo', 'cat', 'octo/cat', date '2026-12-20', now()),"
                + " (2, 'octo', 'dog', 'octo/dog', date '2026-12-28', now())");
        jdbc.update("insert into " + SCHEMA + ".introduction (" + """
                id, run_id, repo_id, rank, previous_rank, planned_volume, volume, final_volume, short_reason,
                analysis_status, hook, one_liner, easy_explanation, reason, evidence_ids, input_tokens, output_tokens,
                cost_usd, analyzed_at, created_at, updated_at, ai_raw_output, ai_failure_reason, detail_doc, entry_kind,
                streak_start_date, return_count, last_intro_date, new_release_tag, label, ai_model, refusal_model,
                refusal_category, refusal_explanation, is_top10, evidence_text, detail)
                values (1, 1, 1, 1, 3, 'FULL', 'SHORT', 'SHORT', 'AI_FAILED',
                'FAILED', '훅', '한 줄', '쉬운 설명', '이유', '["R1"]', 100, 200,
                0.123456, now(), now(), now(), '{"hook":"훅"}', '실패 이유', '{"sections":[]}', 'RETURNED',
                date '2026-12-28', 2, date '2026-12-20', 'v2.0.0', '분류', 'model-a', 'model-b',
                'cyber', '거절 설명', true, '옛 근거 문구', '옛 줄글')
                """);
        jdbc.update("insert into " + SCHEMA + ".introduction (" + """
                id, run_id, repo_id, rank, planned_volume, volume, analysis_status, created_at, updated_at,
                entry_kind, streak_start_date, is_top10)
                values (2, 1, 2, 2, 'FULL', 'FULL', 'PENDING', now(), now(), 'FIRST', date '2026-12-28', false)
                """);
        jdbc.update("insert into " + SCHEMA + ".repo_detail_snapshot (" + """
                id, repo_id, run_id, success, failure_reason, readme, changelog, readme_diff, changelog_added,
                fetched_at, scope, latest_release_tag)
                values (1, 1, 1, true, '일부 실패', '# cat', '## 2.0.0', '+ 새 줄', '## 2.0.0', now(), 'FULL', 'v2.0.0'),
                (2, 2, 1, false, null, null, null, null, null, now(), 'RELEASES_ONLY', null)
                """);
    }

    private List<Map<String, Object>> rows(String table) {
        return jdbc.queryForList("select * from " + SCHEMA + "." + table + " order by id");
    }

    private @Nullable Integer scopeConstraints() {
        return jdbc.queryForObject(
                "select count(*) from pg_constraint where conname = 'ck_repo_detail_snapshot_scope'"
                        + " and connamespace = ?::regnamespace",
                Integer.class,
                SCHEMA);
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
