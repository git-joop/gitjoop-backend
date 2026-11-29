package com.gitjoop.batch.send;

import static org.assertj.core.api.Assertions.assertThat;

import com.gitjoop.core.intro.AnalysisStatus;
import com.gitjoop.core.intro.Introduction;
import com.gitjoop.core.intro.IntroductionRepository;
import com.gitjoop.core.intro.IntroVolume;
import com.gitjoop.core.intro.ShortReason;
import com.gitjoop.core.repo.Repo;
import com.gitjoop.core.repo.RepoRepository;
import com.gitjoop.core.run.DailyRun;
import com.gitjoop.core.run.DailyRunRepository;
import com.gitjoop.core.run.DailyRunStatus;
import com.gitjoop.core.testsupport.PostgresContainerConfiguration;
import com.gitjoop.core.testsupport.TestGitjoopProperties;
import com.gitjoop.core.trending.TrendingEntry;
import com.gitjoop.core.trending.TrendingEntryRepository;
import com.gitjoop.core.trending.TrendingSnapshot;
import com.gitjoop.core.trending.TrendingSnapshotRepository;
import com.gitjoop.core.view.format.DisplayText;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * BE-013 준비 단계 수용 기준을 실제 DB로 확인한다. 설정값 {@code gitjoop.mail.preview-mode=false}
 * ({@link SendStepTest}와 같은 설정이라 스프링 컨텍스트를 함께 쓴다).
 */
@SpringBootTest(classes = SendTestApplication.class, properties = {
        TestGitjoopProperties.PUBLIC_BASE_URL, TestGitjoopProperties.OPERATOR_ADDRESS,
        TestGitjoopProperties.FROM_ADDRESS, "gitjoop.mail.preview-mode=false",
        "spring.jpa.hibernate.ddl-auto=validate"})
@Import(PostgresContainerConfiguration.class)
class PrepareStepTest {

    static final LocalDate TODAY = LocalDate.of(2026, 11, 30);
    static final Instant NOW = SendTestApplication.NOW;
    static final Instant EARLIER = NOW.minusSeconds(3600);

    @Autowired PrepareStep prepareStep;
    @Autowired DailyRunRepository runs;
    @Autowired RepoRepository repos;
    @Autowired TrendingSnapshotRepository snapshots;
    @Autowired TrendingEntryRepository entries;
    @Autowired IntroductionRepository introductions;
    @Autowired JdbcTemplate jdbc;

    @BeforeEach
    void clean() {
        jdbc.execute("truncate table delivery, introduction, release, repo_detail_snapshot, trending_entry,"
                + " trending_snapshot, repository, subscriber, daily_run restart identity cascade");
    }

    @Test
    void 짧은_소개가_된_레포의_최종_분량은_SHORT_나머지는_FULL이다() {
        DailyRun run = analyzedRun();
        intro(run, "ok/one", 1, AnalysisStatus.DONE, null, "1위 훅");
        intro(run, "ai/failed", 2, AnalysisStatus.FAILED, ShortReason.AI_FAILED, null);
        intro(run, "ok/three", 3, AnalysisStatus.DONE, null, "3위 훅");
        intro(run, "detail/failed", 4, AnalysisStatus.NOT_REQUIRED, ShortReason.DETAIL_FAILED, null);
        intro(run, "deadline/passed", 5, AnalysisStatus.DEADLINE_PASSED, ShortReason.DEADLINE_PASSED, null);
        intro(run, "cost/limit", 6, AnalysisStatus.COST_LIMIT, ShortReason.COST_LIMIT, null);

        prepareStep.run(run.getId());

        assertThat(finalVolumes(run)).isEqualTo(Map.of(
                "ok/one", IntroVolume.FULL,
                "ai/failed", IntroVolume.SHORT,
                "ok/three", IntroVolume.FULL,
                "detail/failed", IntroVolume.SHORT,
                "deadline/passed", IntroVolume.SHORT,
                "cost/limit", IntroVolume.SHORT));
    }

    @Test
    void 제목_미리보기_문구를_저장하고_preview를_설정값으로_고정한다() {
        DailyRun run = analyzedRun();
        intro(run, "ok/one", 1, AnalysisStatus.DONE, null, "1위 훅");
        intro(run, "ai/failed", 2, AnalysisStatus.FAILED, ShortReason.AI_FAILED, null);

        prepareStep.run(run.getId());

        DailyRun prepared = runs.findById(run.getId()).orElseThrow();
        assertThat(prepared.getPreview()).isFalse();
        assertThat(prepared.getSubject()).isEqualTo(DisplayText.subject("깃줍", TODAY, 2))
                .isEqualTo("[깃줍] 11/30 오늘 주운 레포 2개");
        assertThat(prepared.getPreheader()).isEqualTo("1위 훅");
        assertThat(prepared.getStatus()).as("상태 전이는 스케줄러(BE-012)").isEqualTo(DailyRunStatus.ANALYZING);
    }

    @Test
    void 이미_고정된_preview는_다시_준비해도_바꾸지_않는다() {
        DailyRun run = analyzedRun();
        run.setPreview(true); // 앞선 준비에서 설정이 켜져 있을 때 고정됨
        runs.save(run);
        intro(run, "ok/one", 1, AnalysisStatus.DONE, null, "1위 훅");

        prepareStep.run(run.getId());
        prepareStep.run(run.getId());

        assertThat(runs.findById(run.getId()).orElseThrow().getPreview()).isTrue();
        assertThat(finalVolumes(run)).isEqualTo(Map.of("ok/one", IntroVolume.FULL));
    }

    @Test
    void 레포의_last_full_intro_date는_갱신하지_않는다() {
        DailyRun run = analyzedRun();
        intro(run, "ok/one", 1, AnalysisStatus.DONE, null, "1위 훅");

        prepareStep.run(run.getId());

        assertThat(jdbc.queryForList("select last_full_intro_date from repository", LocalDate.class))
                .containsOnlyNulls();
    }

    // ── 도우미 ─────────────────────────────────────────────────────────────

    private DailyRun analyzedRun() {
        DailyRun run = runs.save(new DailyRun(TODAY, DailyRunStatus.ANALYZING, EARLIER));
        snapshots.save(new TrendingSnapshot(run, true, 25, EARLIER));
        return run;
    }

    /** AI·상세 수집 결과까지 반영된 소개 행. 짧은 소개 사유가 있으면 앞 단계가 바꾼 대로 {@code volume = SHORT}. */
    private void intro(DailyRun run, String fullName, int rank, AnalysisStatus status, ShortReason shortReason,
            String hook) {
        String[] parts = fullName.split("/");
        Repo repo = repos.save(new Repo(parts[0], parts[1], TODAY, EARLIER));
        TrendingSnapshot snapshot = snapshots.findByRun(run).orElseThrow();
        entries.save(new TrendingEntry(snapshot, repo, rank, "설명", "Java", 1000 * rank, 100 * rank));
        Introduction intro = new Introduction(run, repo, rank, IntroVolume.FULL, EARLIER);
        intro.setTop10(true);
        intro.setAnalysisStatus(status);
        if (shortReason != null) {
            intro.setVolume(IntroVolume.SHORT);
            intro.setShortReason(shortReason);
        } else {
            intro.setHook(hook);
            intro.setOneLiner("한 줄");
        }
        introductions.save(intro);
    }

    private Map<String, IntroVolume> finalVolumes(DailyRun run) {
        List<Map<String, Object>> rows = jdbc.queryForList("select r.full_name, i.final_volume from introduction i"
                + " join repository r on r.id = i.repo_id where i.run_id = ?", run.getId());
        return rows.stream().collect(Collectors.toMap(
                r -> (String) r.get("full_name"),
                r -> IntroVolume.valueOf((String) r.get("final_volume"))));
    }
}
