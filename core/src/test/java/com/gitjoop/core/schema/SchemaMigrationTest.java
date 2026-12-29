package com.gitjoop.core.schema;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.gitjoop.core.delivery.Delivery;
import com.gitjoop.core.delivery.DeliveryRepository;
import com.gitjoop.core.intro.AnalysisStatus;
import com.gitjoop.core.intro.IntroVolume;
import com.gitjoop.core.intro.Introduction;
import com.gitjoop.core.intro.IntroductionRepository;
import com.gitjoop.core.repo.Release;
import com.gitjoop.core.repo.ReleaseRepository;
import com.gitjoop.core.repo.Repo;
import com.gitjoop.core.repo.RepoDetailSnapshot;
import com.gitjoop.core.repo.RepoDetailSnapshotRepository;
import com.gitjoop.core.repo.RepoRepository;
import com.gitjoop.core.run.DailyRun;
import com.gitjoop.core.run.DailyRunRepository;
import com.gitjoop.core.run.DailyRunStatus;
import com.gitjoop.core.subscription.Subscriber;
import com.gitjoop.core.subscription.SubscriberRepository;
import com.gitjoop.core.testsupport.DatabaseCleaner;
import com.gitjoop.core.testsupport.PostgresContainerConfiguration;
import com.gitjoop.core.trending.TrendingEntry;
import com.gitjoop.core.trending.TrendingEntryRepository;
import com.gitjoop.core.trending.TrendingPeriod;
import com.gitjoop.core.trending.TrendingSnapshot;
import com.gitjoop.core.trending.TrendingSnapshotRepository;
import com.gitjoop.core.webhook.ProcessedWebhookEvent;
import com.gitjoop.core.webhook.ProcessedWebhookEventRepository;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.TestPropertySource;

/**
 * 수용 기준: Flyway V1이 적용되고 ddl-auto: validate가 통과한다 (postgres:18).
 * 컨텍스트가 뜬 것 자체가 validate 통과를 뜻하고, 각 엔티티 저장·조회와 핵심 유일 제약을 함께 확인한다.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import(PostgresContainerConfiguration.class)
@TestPropertySource(properties = "spring.jpa.hibernate.ddl-auto=validate")
class SchemaMigrationTest {

    private static final Instant NOW = Instant.parse("2026-11-24T20:00:00Z");
    private static final LocalDate DAY = LocalDate.of(2026, 11, 25);

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    DailyRunRepository runs;

    @Autowired
    RepoRepository repos;

    @Autowired
    TrendingSnapshotRepository snapshots;

    @Autowired
    TrendingEntryRepository entries;

    @Autowired
    RepoDetailSnapshotRepository details;

    @Autowired
    ReleaseRepository releases;

    @Autowired
    IntroductionRepository intros;

    @Autowired
    SubscriberRepository subscribers;

    @Autowired
    DeliveryRepository deliveries;

    @Autowired
    ProcessedWebhookEventRepository webhookEvents;

    /** DB 컨테이너는 다른 테스트 컨텍스트와 함께 쓰므로(TE-009) 남은 행을 비운다. 테스트 트랜잭션과 함께 되돌려진다. */
    @BeforeEach
    void clean() {
        new DatabaseCleaner(jdbc).clean();
    }

    @Test
    void Flyway_V1이_적용된다() {
        // 뒤 티켓의 마이그레이션(V{yyyy}_{MM}_{dd}_{HHmm}, 05-tickets §3.2)이 더해지므로 V1이 처음이고 실패한 것이 없는지만 본다
        assertThat(jdbc.queryForList("select version from flyway_schema_history order by installed_rank", String.class))
                .startsWith("1");
        assertThat(jdbc.queryForObject("select count(*) from flyway_schema_history where not success", Integer.class))
                .isZero();
        assertThat(jdbc.queryForList(
                        "select table_name from information_schema.tables where table_schema = 'public'", String.class))
                .contains(
                        "daily_run",
                        "trending_snapshot",
                        "trending_entry",
                        "repository",
                        "repo_daily_stat",
                        "repo_detail_snapshot",
                        "release",
                        "introduction",
                        "subscriber",
                        "delivery",
                        "processed_webhook_event");
    }

    @Test
    void 모든_엔티티를_저장하고_읽는다() {
        DailyRun run = runs.saveAndFlush(new DailyRun(DAY, DailyRunStatus.COLLECTING, NOW));
        Repo repo = repos.saveAndFlush(new Repo("acme", "turbo-lint", DAY, NOW));
        TrendingSnapshot snapshot =
                snapshots.saveAndFlush(new TrendingSnapshot(run, TrendingPeriod.DAILY, true, 1, NOW));
        entries.saveAndFlush(new TrendingEntry(snapshot, repo, 1, "A linter", "Rust", 45_200, 3_412));
        RepoDetailSnapshot detail = new RepoDetailSnapshot(repo, run, true, NOW);
        detail.setReadme("# turbo-lint");
        details.saveAndFlush(detail);
        releases.saveAndFlush(
                new Release(repo, "v2.0.0", "v2.0.0", "notes", "https://github.com/acme/turbo-lint", NOW, NOW));
        Introduction intro = new Introduction(run, repo, 1, IntroVolume.FULL, NOW);
        intro.recordResponse(0, 0, new BigDecimal("0.123456"), "{}", NOW);
        intros.saveAndFlush(intro);
        Subscriber subscriber = subscribers.saveAndFlush(new Subscriber("reader@example.com", "unsub-token", NOW));
        deliveries.saveAndFlush(Delivery.forSubscriber(run, subscriber, NOW));
        webhookEvents.saveAndFlush(new ProcessedWebhookEvent("msg_1", "email.bounced", NOW));

        assertThat(runs.findByRunDate(DAY))
                .get()
                .extracting(DailyRun::getStatus)
                .isEqualTo(DailyRunStatus.COLLECTING);
        assertThat(repos.findByFullName("acme/turbo-lint")).isPresent();
        assertThat(entries.findBySnapshotOrderByRankAsc(snapshot)).hasSize(1);
        assertThat(details.findByRepoAndRun(repo, run))
                .get()
                .extracting(RepoDetailSnapshot::getReadme)
                .isEqualTo("# turbo-lint");
        assertThat(intros.findOfRunForRepo(run, repo)).singleElement().satisfies(i -> {
            assertThat(i.getVolume()).isEqualTo(IntroVolume.FULL);
            assertThat(i.getAnalysisStatus()).isEqualTo(AnalysisStatus.PENDING);
            assertThat(i.getCostUsd()).isEqualByComparingTo("0.123456");
        });
        assertThat(deliveries.findAll())
                .filteredOn(d -> d.getRun().getId().equals(run.getId()))
                .hasSize(1);
        assertThat(webhookEvents.existsById("msg_1")).isTrue();
    }

    @Test
    void AI_원본_출력과_실패_이유를_저장하고_읽는다_긴_본문도_text라_그대로() {
        DailyRun run = runs.saveAndFlush(new DailyRun(DAY, DailyRunStatus.ANALYZING, NOW));
        Repo repo = repos.saveAndFlush(new Repo("acme", "raw", DAY, NOW));
        Introduction intro = new Introduction(run, repo, 1, IntroVolume.FULL, NOW);
        String body = "{\"hook\":\"" + "가".repeat(20_000) + "\"";
        intro.recordResponse(100, 16_000, new BigDecimal("0.32"), body, NOW);
        intro.failAnalysis("응답이 MAX_TOKENS로 끝남", NOW);
        intros.saveAndFlush(intro);

        assertThat(jdbc.queryForMap(
                        "select ai_raw_output, ai_failure_reason from introduction where id = ?", intro.getId()))
                .containsEntry("ai_raw_output", body)
                .containsEntry("ai_failure_reason", "응답이 MAX_TOKENS로 끝남");

        Introduction empty = intros.saveAndFlush(new Introduction(
                run, repos.saveAndFlush(new Repo("acme", "none", DAY, NOW)), 2, IntroVolume.FULL, NOW));
        assertThat(jdbc.queryForMap(
                        "select ai_raw_output, ai_failure_reason from introduction where id = ?", empty.getId()))
                .containsEntry("ai_raw_output", null)
                .containsEntry("ai_failure_reason", null);
    }

    @Test
    void 같은_날_daily_run은_하나뿐이다() {
        runs.saveAndFlush(new DailyRun(DAY, DailyRunStatus.COLLECTING, NOW));
        assertThatThrownBy(() -> runs.saveAndFlush(new DailyRun(DAY, DailyRunStatus.COLLECTING, NOW)))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void 같은_날_같은_구독자_발송_행은_하나뿐이다() {
        DailyRun run = runs.saveAndFlush(new DailyRun(DAY, DailyRunStatus.SENDING, NOW));
        Subscriber s = subscribers.saveAndFlush(new Subscriber("reader@example.com", "unsub-token", NOW));
        deliveries.saveAndFlush(Delivery.forSubscriber(run, s, NOW));

        assertThatThrownBy(() -> deliveries.saveAndFlush(Delivery.forSubscriber(run, s, NOW)))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void 미리보기_운영자_발송_행도_하루_하나뿐이다() {
        DailyRun run = runs.saveAndFlush(new DailyRun(DAY, DailyRunStatus.SENDING, NOW));
        deliveries.saveAndFlush(Delivery.forOperator(run, NOW));

        assertThatThrownBy(() -> deliveries.saveAndFlush(Delivery.forOperator(run, NOW)))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void 구독자를_지우면_발송_행도_함께_지워진다() {
        DailyRun run = runs.saveAndFlush(new DailyRun(DAY, DailyRunStatus.SENDING, NOW));
        Subscriber s = subscribers.saveAndFlush(new Subscriber("reader@example.com", "unsub-token", NOW));
        deliveries.saveAndFlush(Delivery.forSubscriber(run, s, NOW));

        jdbc.update("delete from subscriber where id = ?", s.getId());

        assertThat(jdbc.queryForObject("select count(*) from delivery", Integer.class))
                .isZero();
    }

    @Test
    void 같은_날_같은_레포_소개_행은_하나뿐이다() {
        DailyRun run = runs.saveAndFlush(new DailyRun(DAY, DailyRunStatus.SELECTING, NOW));
        Repo repo = repos.saveAndFlush(new Repo("acme", "turbo-lint", DAY, NOW));
        intros.saveAndFlush(new Introduction(run, repo, 1, IntroVolume.FULL, NOW));

        assertThatThrownBy(() -> intros.saveAndFlush(new Introduction(run, repo, 1, IntroVolume.SHORT, NOW)))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void V15_1_적용_뒤에는_BASELINE_상태와_CAP_EXCEEDED_사유가_DB_제약에_없다() {
        assertThat(jdbc.queryForList("select version from flyway_schema_history where success", String.class))
                .contains("15.1");
        String status = constraint("ck_daily_run_status");
        String shortReason = constraint("ck_introduction_short_reason");

        assertThat(status)
                .doesNotContain("BASELINE")
                .contains(
                        "COLLECTING",
                        "COLLECT_FAILED",
                        "MISSED",
                        "SELECTING",
                        "FETCHING_DETAIL",
                        "ANALYZING",
                        "READY",
                        "SENDING",
                        "SENT",
                        "SEND_MISSED");
        assertThat(shortReason)
                .doesNotContain("CAP_EXCEEDED")
                .contains("DETAIL_FAILED", "AI_FAILED", "DEADLINE_PASSED", "COST_LIMIT");
    }

    @Test
    void V15_1_적용_뒤에_BASELINE_상태는_저장할_수_없다() {
        DailyRun run = runs.saveAndFlush(new DailyRun(DAY, DailyRunStatus.SELECTING, NOW));

        assertThatThrownBy(() -> jdbc.update("update daily_run set status = 'BASELINE' where id = ?", run.getId()))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void V15_1_적용_뒤에_CAP_EXCEEDED_사유는_저장할_수_없다() {
        DailyRun run = runs.saveAndFlush(new DailyRun(DAY, DailyRunStatus.SELECTING, NOW));
        Repo repo = repos.saveAndFlush(new Repo("acme", "turbo-lint", DAY, NOW));
        Introduction intro = intros.saveAndFlush(new Introduction(run, repo, 1, IntroVolume.FULL, NOW));

        assertThatThrownBy(() -> jdbc.update(
                        "update introduction set short_reason = 'CAP_EXCEEDED' where id = ?", intro.getId()))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void V16_1_적용_뒤에는_쓰지_않는_선별_칸과_CHANGE_분량이_없다() {
        assertThat(jdbc.queryForList("select version from flyway_schema_history where success", String.class))
                .contains("16.1");
        assertThat(columns("introduction"))
                .doesNotContain(
                        "is_new_entry",
                        "is_reentry",
                        "already_introduced",
                        "prev_appearance_start",
                        "prev_appearance_end",
                        "prev_best_rank",
                        "top10_streak_days",
                        "change_summary")
                .contains("rank", "previous_rank", "planned_volume", "volume", "final_volume");
        assertThat(columns("repository")).doesNotContain("last_full_intro_date").contains("first_seen_date");
        for (String name :
                new String[] {"ck_introduction_planned_volume", "ck_introduction_volume", "ck_introduction_final_volume"
                }) {
            assertThat(constraint(name)).doesNotContain("CHANGE").contains("FULL", "SHORT");
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"planned_volume", "volume", "final_volume"})
    void V16_1_적용_뒤에_CHANGE_분량은_저장할_수_없다(String column) {
        DailyRun run = runs.saveAndFlush(new DailyRun(DAY, DailyRunStatus.SELECTING, NOW));
        Repo repo = repos.saveAndFlush(new Repo("acme", "turbo-lint", DAY, NOW));
        Introduction intro = intros.saveAndFlush(new Introduction(run, repo, 1, IntroVolume.FULL, NOW));

        assertThatThrownBy(() ->
                        jdbc.update("update introduction set " + column + " = 'CHANGE' where id = ?", intro.getId()))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void BE_019_적용_뒤에는_외부_AI_글_칸이_text이고_레포_이름_함수_인덱스가_있다() {
        assertThat(columnType("daily_run", "subject")).isEqualTo("text");
        assertThat(columnType("daily_run", "preheader")).isEqualTo("text");
        assertThat(columnType("release", "tag")).isEqualTo("text");
        assertThat(columnType("release", "name")).isEqualTo("text");
        assertThat(columnType("release", "html_url")).isEqualTo("text");

        assertThat(jdbc.queryForObject(
                        "select indexdef from pg_indexes where schemaname = 'public'"
                                + " and tablename = 'repository' and indexname = 'ix_repository_full_name_lower'",
                        String.class))
                .contains("lower((full_name)::text)");
    }

    /** BE-136: 엔티티는 다섯 칸을 모른다. NOT NULL 칸은 DB 기본값으로 채워지고, 칸은 이전 이미지가 읽게 남아 있다. */
    @Test
    void 쓰지_않는_다섯_칸은_남아_있고_엔티티로_저장하면_기본값이나_null이다() {
        DailyRun run = runs.saveAndFlush(new DailyRun(DAY, DailyRunStatus.SELECTING, NOW));
        Repo repo = repos.saveAndFlush(new Repo("acme", "turbo-lint", DAY, NOW));
        intros.saveAndFlush(new Introduction(run, repo, 1, IntroVolume.FULL, NOW));
        details.saveAndFlush(new RepoDetailSnapshot(repo, run, true, NOW));

        assertThat(jdbc.queryForMap("select is_top10, evidence_text, detail from introduction"))
                .containsEntry("is_top10", true)
                .containsEntry("evidence_text", null)
                .containsEntry("detail", null);
        assertThat(jdbc.queryForMap("select scope, latest_release_tag from repo_detail_snapshot"))
                .containsEntry("scope", "FULL")
                .containsEntry("latest_release_tag", null);
    }

    private String columnType(String table, String column) {
        return jdbc.queryForObject(
                "select data_type from information_schema.columns"
                        + " where table_schema = 'public' and table_name = ? and column_name = ?",
                String.class,
                table,
                column);
    }

    private List<String> columns(String table) {
        return jdbc.queryForList(
                "select column_name from information_schema.columns"
                        + " where table_schema = 'public' and table_name = ?",
                String.class,
                table);
    }

    private String constraint(String name) {
        return jdbc.queryForObject(
                "select pg_get_constraintdef(oid) from pg_constraint where conname = ?", String.class, name);
    }
}
