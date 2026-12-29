package com.gitjoop.batch.analyze;

import static org.assertj.core.api.Assertions.assertThat;

import com.gitjoop.batch.llm.LlmClientException;
import com.gitjoop.batch.llm.LlmRequest;
import com.gitjoop.core.config.CoreConfiguration;
import com.gitjoop.core.config.GitjoopProperties;
import com.gitjoop.core.describe.DescriptionCategory;
import com.gitjoop.core.describe.DescriptionHow;
import com.gitjoop.core.describe.DescriptionKind;
import com.gitjoop.core.describe.RepoDescription;
import com.gitjoop.core.describe.RepoDescriptionContent;
import com.gitjoop.core.describe.RepoDescriptionRepository;
import com.gitjoop.core.intro.AnalysisStatus;
import com.gitjoop.core.intro.EntryKind;
import com.gitjoop.core.intro.IntroVolume;
import com.gitjoop.core.intro.Introduction;
import com.gitjoop.core.intro.IntroductionRepository;
import com.gitjoop.core.intro.ShortReason;
import com.gitjoop.core.repo.Release;
import com.gitjoop.core.repo.ReleaseRepository;
import com.gitjoop.core.repo.Repo;
import com.gitjoop.core.repo.RepoDetailDocument;
import com.gitjoop.core.repo.RepoDetailDocumentRepository;
import com.gitjoop.core.repo.RepoDetailSnapshot;
import com.gitjoop.core.repo.RepoDetailSnapshotRepository;
import com.gitjoop.core.repo.RepoDocumentKind;
import com.gitjoop.core.repo.RepoRepository;
import com.gitjoop.core.run.DailyRun;
import com.gitjoop.core.run.DailyRunRepository;
import com.gitjoop.core.run.DailyRunStatus;
import com.gitjoop.core.testsupport.DatabaseCleaner;
import com.gitjoop.core.testsupport.MutableClock;
import com.gitjoop.core.testsupport.PostgresContainerConfiguration;
import com.gitjoop.core.testsupport.TestGitjoopProperties;
import com.gitjoop.core.trending.TrendingEntry;
import com.gitjoop.core.trending.TrendingEntryRepository;
import com.gitjoop.core.trending.TrendingPeriod;
import com.gitjoop.core.trending.TrendingSnapshot;
import com.gitjoop.core.trending.TrendingSnapshotRepository;
import jakarta.persistence.EntityManager;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZonedDateTime;
import java.util.List;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;

/**
 * BE-080: 다시 돌아온 소개(02-architecture.md §2.5 "4단계 다시 돌아온 소개", F-022~F-025, F-032, F-038). 비교 기준은 마지막
 * 소개일의 상세 수집이고, 변화가 없으면 AI를 부르지 않고 {@code NO_CHANGE}, 변화가 있으면 다시 돌아온 소개 형식으로 1번 부른다.
 */
@SpringBootTest(
        classes = LlmAnalyzeStepTest.App.class,
        properties = {
            TestGitjoopProperties.PUBLIC_BASE_URL,
            TestGitjoopProperties.OPERATOR_ADDRESS,
            TestGitjoopProperties.FROM_ADDRESS,
            "gitjoop.analyze.concurrency=1"
        })
@Import(PostgresContainerConfiguration.class)
class ReturnAnalyzeStepTest {

    /** 처음 소개(상세 수집 A). */
    static final LocalDate A = LocalDate.of(2026, 12, 1);
    /** 계속 있는 레포였던 날(상세 수집 B, C). */
    static final LocalDate B = LocalDate.of(2026, 12, 2);

    static final LocalDate C = LocalDate.of(2026, 12, 5);
    /** 다시 돌아온 날(상세 수집 F). */
    static final LocalDate F = LocalDate.of(2026, 12, 13);

    static final String README_A = "# cat\n\n설치 방법\n";
    static final String README_C = "# cat\n\n설치 방법\n\n브라우저 확장 지원\n";
    static final String CHANGELOG_A = "# Changelog\n\n## 1.0.0\n- 첫 버전\n";
    static final String CHANGELOG_C = "# Changelog\n\n## 2.0.0\n- 브라우저 확장 추가\n\n## 1.0.0\n- 첫 버전\n";

    static final String RETURN_JSON = """
            {"hook":"v3.0을 내고 탑10에 돌아왔어요","reason":"마지막 소개 뒤 브라우저 확장이 생겼어요.","evidenceIds":["release:v3.0.0","readme","release:v9.9.9"]}""";

    @Autowired
    LlmAnalyzeStep step;

    @Autowired
    ScriptedLlmClient llm;

    @Autowired
    MutableClock clock;

    @Autowired
    DailyRunRepository runs;

    @Autowired
    RepoRepository repos;

    @Autowired
    IntroductionRepository introductions;

    @Autowired
    TrendingSnapshotRepository snapshots;

    @Autowired
    TrendingEntryRepository entries;

    @Autowired
    RepoDetailSnapshotRepository details;

    @Autowired
    RepoDetailDocumentRepository documents;

    @Autowired
    ReleaseRepository releases;

    @Autowired
    RepoDescriptionRepository descriptions;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    GitjoopProperties properties;

    @Autowired
    AnalysisInputLoader inputs;

    @Autowired
    IntroductionResultWriter writer;

    @Autowired
    CostLimitAlerter costs;

    @Autowired
    LlmAnalyzeStepTest.RecordingAlerts alerts;

    @Autowired
    EntityManager em;

    @Autowired
    PlatformTransactionManager transactionManager;

    Reanalyzer reanalyzer;

    @BeforeEach
    void setUp() {
        new DatabaseCleaner(jdbc).clean();
        llm.reset();
        alerts.sent.clear();
        reanalyzer = new Reanalyzer(llm, inputs, writer, costs, properties);
    }

    // ── 도우미 ──────────────────────────────────────────────

    DailyRun run(LocalDate date, DailyRunStatus status) {
        clock.set(date, LocalTime.of(5, 0));
        DailyRun run = runs.save(new DailyRun(date, status, clock.instant()));
        snapshots.save(new TrendingSnapshot(run, TrendingPeriod.DAILY, true, 25, clock.instant()));
        clock.set(date, LocalTime.of(6, 30));
        return run;
    }

    Repo repo(String fullName) {
        String[] parts = fullName.split("/", -1);
        return repos.findByFullName(fullName)
                .orElseGet(() -> repos.save(new Repo(parts[0], parts[1], A, clock.instant())));
    }

    static Instant at(LocalDate date, int hour) {
        return ZonedDateTime.of(date.atTime(hour, 0), CoreConfiguration.ZONE).toInstant();
    }

    /** 그날 목록 항목과 06:00 상세 수집. */
    void detail(DailyRun run, String fullName, int rank, boolean success, String readme, @Nullable String changelog) {
        Repo repo = repo(fullName);
        entries.save(new TrendingEntry(
                snapshots.findByRun(run).orElseThrow(), repo, rank, fullName + " 설명", "Go", 20_000 + rank, 300 + rank));
        RepoDetailSnapshot d = new RepoDetailSnapshot(repo, run, success, at(run.getRunDate(), 6));
        d.setReadme(success ? readme : null);
        d.setChangelog(success ? changelog : null);
        details.save(d);
    }

    Introduction intro(
            DailyRun run,
            String fullName,
            int rank,
            IntroVolume planned,
            EntryKind kind,
            @Nullable LocalDate lastIntro) {
        Introduction intro = new Introduction(run, repo(fullName), rank, planned, clock.instant());
        intro.recordEntry(kind, run.getRunDate(), kind == EntryKind.RETURNED ? 2 : null, lastIntro);
        return introductions.save(intro);
    }

    /** 처음 소개(A) → 계속 있는 레포(B, C) → 다시 돌아온 날(F) 대기 행. A·B·C는 공개된 날(SENT). */
    Introduction returnedWithHistory(String fullName, int rank, String readmeF, String changelogF) {
        DailyRun a = runOn(A);
        detail(a, fullName, rank, true, README_A, CHANGELOG_A);
        Introduction first = intro(a, fullName, rank, IntroVolume.FULL, EntryKind.FIRST, null);
        first.recordAnalysis("첫 소개", null, "그때의 한 줄", "쉽게", null, "[]", "{}", clock.instant());
        introductions.save(first);
        DailyRun b = runOn(B);
        detail(b, fullName, rank, true, README_A, CHANGELOG_A);
        intro(b, fullName, rank, IntroVolume.LINE, EntryKind.STAYING, null);
        DailyRun c = runOn(C);
        detail(c, fullName, rank, true, README_C, CHANGELOG_C);
        intro(c, fullName, rank, IntroVolume.LINE, EntryKind.STAYING, null);
        DailyRun f = runOn(F);
        detail(f, fullName, rank, true, readmeF, changelogF);
        return intro(f, fullName, rank, IntroVolume.RETURN, EntryKind.RETURNED, A);
    }

    DailyRun runOn(LocalDate date) {
        return runs.findByRunDate(date)
                .orElseGet(() -> run(date, date.equals(F) ? DailyRunStatus.ANALYZING : DailyRunStatus.SENT));
    }

    void release(String fullName, String tag, Instant publishedAt) {
        releases.save(new Release(repo(fullName), tag, tag, tag + " 릴리스 노트", null, publishedAt, clock.instant()));
    }

    void describe(String fullName, String summary) {
        Repo repo = repo(fullName);
        RepoDetailSnapshot source = details.findAll().stream()
                .filter(s -> s.getRepo().getId().equals(repo.getId()))
                .findFirst()
                .orElseThrow();
        descriptions.save(new RepoDescription(
                repo.getId(),
                DescriptionKind.NEW,
                A,
                new RepoDescriptionContent(
                        summary,
                        List.of("기능 하나"),
                        DescriptionCategory.AI_LLM,
                        List.of("무엇"),
                        new DescriptionHow(List.of("이렇게 써요."), null),
                        List.of("누가"),
                        null),
                source.getId(),
                clock.instant()));
    }

    Introduction reload(Introduction intro) {
        return introductions.findById(intro.getId()).orElseThrow();
    }

    long runIdOf(LocalDate date) {
        return runs.findByRunDate(date).orElseThrow().getId();
    }

    void runF() {
        clock.set(F, LocalTime.of(6, 30));
        step.run(runIdOf(F));
    }

    // ── 비교 기준 ──────────────────────────────────────────

    @Test
    void BE_123_그날_저장된_레포_문서가_있어도_다시_돌아온_소개의_입력에는_없다() {
        Introduction returned = returnedWithHistory("octo/cat", 2, README_C, CHANGELOG_C);
        details.findAll()
                .forEach(d -> documents.save(
                        new RepoDetailDocument(d, 1, RepoDocumentKind.START, "docs/start.md", "레포 문서 본문")));
        llm.defaultBehavior = r -> ScriptedLlmClient.ok(RETURN_JSON);

        runF();

        LlmRequest request = llm.requestFor("octo/cat");
        assertThat(request.systemPrompt() + request.userPrompt())
                .doesNotContain("repo_doc", "저장소 문서", "레포 문서", "docs/start.md");
        assertThat(reload(returned).getAnalysisStatus()).isEqualTo(AnalysisStatus.DONE);
    }

    @Test
    void BE_131_긴_README여도_뒤쪽에서_고른_부분은_다시_돌아온_소개의_입력에_없다() {
        String readme = AnalysisPromptReadmeTailTest.HEAD + "## Telemetry\n\nWe collect usage data.\n";
        returnedWithHistory("octo/cat", 2, readme, CHANGELOG_C);
        llm.defaultBehavior = r -> ScriptedLlmClient.ok(RETURN_JSON);

        runF();

        LlmRequest request = llm.requestFor("octo/cat");
        assertThat(request.systemPrompt() + request.userPrompt()).doesNotContain("readme_part", "골라낸 부분");
    }

    @Test
    void 비교_기준은_마지막_소개일의_상세_수집이고_그사이_계속_있던_날의_수집이_아니다() {
        Introduction returned = returnedWithHistory("octo/cat", 2, README_C, CHANGELOG_C);
        release("octo/cat", "v1.0.0", at(A, 3)); // A 수집 전
        release("octo/cat", "v2.0.0", at(B, 12)); // A 뒤, C 전
        release("octo/cat", "v3.0.0", at(F, 1)); // C 뒤
        llm.defaultBehavior = r -> ScriptedLlmClient.ok(RETURN_JSON);

        runF();

        assertThat(llm.requests).hasSize(1);
        LlmRequest request = llm.requestFor("octo/cat");
        assertThat(request.systemPrompt()).isEqualTo(AnalysisPrompt.RETURN_SYSTEM_PROMPT);
        assertThat(request.jsonSchema()).isEqualTo(AnalysisPrompt.RETURN_JSON_SCHEMA);
        assertThat(request.userPrompt())
                .contains(
                        "- 마지막 소개일: 2026-12-01 (오늘 기준 12일 전)",
                        "## README 바뀐 부분 (마지막 소개일의 상세 수집과 비교, unified diff)\n<readme_diff>",
                        "+브라우저 확장 지원",
                        "## CHANGELOG 추가분 (마지막 소개일의 상세 수집 이후)\n<changelog_added>",
                        "- 브라우저 확장 추가",
                        "### v3.0.0",
                        "### v2.0.0",
                        "- release:v3.0.0\n- release:v2.0.0\n- readme\n- changelog\n")
                .doesNotContain("v1.0.0", "## README\n", "easyExplanation");
        assertThat(reload(returned).getAnalysisStatus()).isEqualTo(AnalysisStatus.DONE);
    }

    @Test
    void 마지막_소개일의_상세_수집이_실패했으면_그_이전_가장_최근_성공_수집이_바탕이다() {
        DailyRun before = run(LocalDate.of(2026, 11, 28), DailyRunStatus.SENT);
        detail(before, "octo/cat", 4, true, "# cat\n\n아주 옛날 README\n", null);
        DailyRun a = run(A, DailyRunStatus.SENT);
        detail(a, "octo/cat", 4, false, "", null);
        intro(a, "octo/cat", 4, IntroVolume.FULL, EntryKind.FIRST, null);
        DailyRun f = run(F, DailyRunStatus.ANALYZING);
        detail(f, "octo/cat", 4, true, README_A, null);
        intro(f, "octo/cat", 4, IntroVolume.RETURN, EntryKind.RETURNED, A);
        llm.defaultBehavior = r -> ScriptedLlmClient.ok(RETURN_JSON);

        runF();

        assertThat(llm.requestFor("octo/cat").userPrompt())
                .contains("-아주 옛날 README", "+설치 방법")
                .contains("- readme\n");
    }

    @Test
    void 바탕_수집이_없으면_변화_없음이라_AI를_부르지_않는다() {
        DailyRun a = run(A, DailyRunStatus.SENT);
        detail(a, "octo/cat", 4, false, "", null);
        intro(a, "octo/cat", 4, IntroVolume.FULL, EntryKind.FIRST, null);
        DailyRun f = run(F, DailyRunStatus.ANALYZING);
        detail(f, "octo/cat", 4, true, README_A, null);
        Introduction returned = intro(f, "octo/cat", 4, IntroVolume.RETURN, EntryKind.RETURNED, A);
        release("octo/cat", "v3.0.0", at(F, 1));

        runF();

        assertThat(llm.requests).isEmpty();
        assertThat(reload(returned).getAnalysisStatus()).isEqualTo(AnalysisStatus.NO_CHANGE);
    }

    // ── 변화 없음 ──────────────────────────────────────────

    @Test
    void 변화가_없으면_AI를_부르지_않고_NO_CHANGE이며_한_문장_설명은_레포_설명_요약_없으면_최근_공개_전체_소개다() {
        Introduction described = returnedWithHistory("octo/cat", 1, README_A, CHANGELOG_A);
        jdbc.update("update repo_detail_snapshot set readme = ?, changelog = ?", README_A, CHANGELOG_A);
        Introduction fallback = returnedWithHistory("octo/dog", 2, README_A, CHANGELOG_A);
        jdbc.update("update repo_detail_snapshot set readme = ?, changelog = ?", README_A, CHANGELOG_A);
        describe("octo/cat", "회의록을 정리해 주는 도구예요.");

        runF();

        assertThat(llm.requests).isEmpty();
        assertThat(List.of(reload(described), reload(fallback))).allSatisfy(i -> {
            assertThat(i.getAnalysisStatus()).isEqualTo(AnalysisStatus.NO_CHANGE);
            assertThat(i.getVolume()).isEqualTo(IntroVolume.RETURN);
            assertThat(i.getShortReason()).isNull();
            assertThat(i.getHook()).isNull();
            assertThat(i.getReason()).isNull();
            assertThat(i.getCostUsd()).isNull();
        });
        assertThat(reload(described).getOneLiner()).isEqualTo("회의록을 정리해 주는 도구예요.");
        assertThat(reload(fallback).getOneLiner()).isEqualTo("그때의 한 줄");
    }

    @Test
    void 마감이_지났어도_변화_없는_RETURN_행은_짧은_소개가_아니라_NO_CHANGE다() {
        Introduction unchanged = returnedWithHistory("octo/cat", 1, README_A, CHANGELOG_A);
        jdbc.update("update repo_detail_snapshot set readme = ?, changelog = ?", README_A, CHANGELOG_A);
        Introduction changed = returnedWithHistory("octo/dog", 2, README_C, CHANGELOG_C);
        clock.set(F, LocalTime.of(7, 55));

        step.run(runIdOf(F));

        assertThat(llm.requests).isEmpty();
        assertThat(reload(unchanged).getAnalysisStatus()).isEqualTo(AnalysisStatus.NO_CHANGE);
        assertThat(reload(unchanged).getVolume()).isEqualTo(IntroVolume.RETURN);
        assertThat(reload(changed).getAnalysisStatus()).isEqualTo(AnalysisStatus.DEADLINE_PASSED);
        assertThat(reload(changed).getShortReason()).isEqualTo(ShortReason.DEADLINE_PASSED);
    }

    @Test
    void 비용_한도를_넘었어도_변화_없는_RETURN_행은_NO_CHANGE이고_변화_있는_행은_비용_한도_짧은_소개다() {
        Introduction unchanged = returnedWithHistory("octo/cat", 1, README_A, CHANGELOG_A);
        jdbc.update("update repo_detail_snapshot set readme = ?, changelog = ?", README_A, CHANGELOG_A);
        Introduction changed = returnedWithHistory("octo/dog", 2, README_C, CHANGELOG_C);
        Introduction full = intro(runOn(F), "octo/new", 3, IntroVolume.FULL, EntryKind.FIRST, null);
        jdbc.update(
                "update introduction set cost_usd = ? where id = ?",
                properties.llm().dailyCostLimitUsd().add(BigDecimal.ONE),
                full.getId());

        runF();

        assertThat(llm.requests).isEmpty();
        assertThat(reload(unchanged).getAnalysisStatus()).isEqualTo(AnalysisStatus.NO_CHANGE);
        assertThat(reload(changed).getAnalysisStatus()).isEqualTo(AnalysisStatus.COST_LIMIT);
        assertThat(reload(changed).getShortReason()).isEqualTo(ShortReason.COST_LIMIT);
    }

    // ── 변화 없는 행의 저장 실패 (BE-095) ─────────────────

    /** 변화 없는 RETURN 행 저장({@code saveNoChange})에서 예외를 던지는 저장기로 만든 단계. */
    LlmAnalyzeStep stepFailingNoChange() {
        IntroductionResultWriter failing = new IntroductionResultWriter(em, introductions, transactionManager, clock) {
            @Override
            boolean saveNoChange(AnalysisInputLoader.Unchanged unchanged) {
                throw new IllegalStateException("저장 오류");
            }
        };
        return new LlmAnalyzeStep(llm, inputs, failing, costs, properties, clock);
    }

    static void assertSweptAsFailed(Introduction saved) {
        assertThat(saved.getAnalysisStatus()).isEqualTo(AnalysisStatus.FAILED);
        assertThat(saved.getVolume()).isEqualTo(IntroVolume.SHORT);
        assertThat(saved.getShortReason()).isEqualTo(ShortReason.AI_FAILED);
        assertThat(saved.getAiFailureReason()).isEqualTo("처리 중 오류로 결과를 저장하지 못함");
    }

    @Test
    void 변화_없는_RETURN_행만_대기이고_그_저장이_실패하면_단계_끝에_AI_실패_짧은_소개가_된다() {
        Introduction unchanged = returnedWithHistory("octo/cat", 1, README_A, CHANGELOG_A);
        jdbc.update("update repo_detail_snapshot set readme = ?, changelog = ?", README_A, CHANGELOG_A);
        clock.set(F, LocalTime.of(6, 30));

        stepFailingNoChange().run(runIdOf(F));

        assertThat(llm.requests).isEmpty();
        assertSweptAsFailed(reload(unchanged));
    }

    @Test
    void 변화_없는_RETURN_행_저장이_실패해도_다른_대기_행은_분석되고_그_행은_단계_끝에_AI_실패가_된다() {
        Introduction unchanged = returnedWithHistory("octo/cat", 1, README_A, CHANGELOG_A);
        jdbc.update("update repo_detail_snapshot set readme = ?, changelog = ?", README_A, CHANGELOG_A);
        Introduction changed = returnedWithHistory("octo/dog", 2, README_C, CHANGELOG_C);
        llm.defaultBehavior = r -> ScriptedLlmClient.ok(RETURN_JSON);
        clock.set(F, LocalTime.of(6, 30));

        stepFailingNoChange().run(runIdOf(F));

        assertThat(llm.requests).hasSize(1);
        assertThat(reload(changed).getAnalysisStatus()).isEqualTo(AnalysisStatus.DONE);
        assertSweptAsFailed(reload(unchanged));
    }

    // ── 변화 있음 ──────────────────────────────────────────

    @Test
    void 변화가_있으면_다시_돌아온_소개로_저장하고_허용된_근거만_남긴다() {
        Introduction returned = returnedWithHistory("octo/cat", 1, README_C, CHANGELOG_C);
        release("octo/cat", "v3.0.0", at(F, 1));
        describe("octo/cat", "회의록을 정리해 주는 도구예요.");
        llm.defaultBehavior = r -> ScriptedLlmClient.ok(RETURN_JSON);

        runF();

        assertThat(llm.requests).hasSize(1);
        assertThat(llm.requestFor("octo/cat").userPrompt())
                .contains("## 지금 저장소 설명 (JSON)", "\"summary\" : \"회의록을 정리해 주는 도구예요.\"");
        Introduction saved = reload(returned);
        assertThat(saved.getAnalysisStatus()).isEqualTo(AnalysisStatus.DONE);
        assertThat(saved.getVolume()).isEqualTo(IntroVolume.RETURN);
        assertThat(saved.getHook()).isEqualTo("v3.0을 내고 탑10에 돌아왔어요");
        assertThat(saved.getReason()).isEqualTo("마지막 소개 뒤 브라우저 확장이 생겼어요.");
        assertThat(saved.getEvidenceIds()).isEqualTo("[\"release:v3.0.0\",\"readme\"]");
        assertThat(saved.getOneLiner()).isEqualTo("회의록을 정리해 주는 도구예요.");
        assertThat(saved.getEasyExplanation()).isNull();
        assertThat(saved.getDetailDoc()).isNull();
        assertThat(saved.getAiRawOutput()).isEqualTo(RETURN_JSON);
        assertThat(saved.getCostUsd()).isPositive();
    }

    // ── 레포 교정 (BE-153, 02-architecture.md §4.9) ──────────────────

    void correct(String fullName, String summary) {
        jdbc.update(
                "insert into repo_correction (repo_id, category, category_date, summary, summary_date)"
                        + " values (?, 'MEDIA', ?, ?, ?)",
                repo(fullName).getId(),
                F,
                summary,
                F);
    }

    @Test
    void 고친_한_문장_설명은_변화_없는_행에_저장되고_이미_저장된_소개는_바뀌지_않는다() {
        Introduction returned = returnedWithHistory("octo/cat", 1, README_A, CHANGELOG_A);
        jdbc.update("update repo_detail_snapshot set readme = ?, changelog = ?", README_A, CHANGELOG_A);
        describe("octo/cat", "AI가 쓴 설명");
        correct("octo/cat", "운영자가 고친 설명");

        runF();

        assertThat(llm.requests).isEmpty();
        assertThat(reload(returned).getOneLiner()).isEqualTo("운영자가 고친 설명");

        jdbc.update("update repo_correction set summary = '나중에 또 고친 설명'");
        assertThat(reload(returned).getOneLiner()).isEqualTo("운영자가 고친 설명");
        assertThat(introductions.findAll())
                .extracting(Introduction::getOneLiner)
                .containsExactlyInAnyOrder("그때의 한 줄", null, null, "운영자가 고친 설명");
    }

    @Test
    void 고쳐도_AI에_넘기는_글은_글자까지_같고_저장하는_한_문장_설명만_고친_값이다() {
        Introduction returned = returnedWithHistory("octo/cat", 1, README_C, CHANGELOG_C);
        release("octo/cat", "v3.0.0", at(F, 1));
        describe("octo/cat", "AI가 쓴 설명");
        llm.defaultBehavior = r -> ScriptedLlmClient.ok(RETURN_JSON);
        runF();
        LlmRequest before = llm.requestFor("octo/cat");
        assertThat(reload(returned).getOneLiner()).isEqualTo("AI가 쓴 설명");

        correct("octo/cat", "운영자가 고친 설명");
        reanalyzer.reanalyze(returned.getId());

        assertThat(llm.requests).hasSize(2);
        assertThat(llm.requestFor("octo/cat")).isEqualTo(before);
        assertThat(before.userPrompt()).contains("AI가 쓴 설명");
        assertThat(reload(returned).getOneLiner()).isEqualTo("운영자가 고친 설명");
    }

    /** BE-108: 다시 돌아온 소개는 제목만 길이를 보고, 다시 분석도 같다. */
    @Test
    void 제목이_40자를_넘어도_그대로_저장하고_정기_분석과_다시_분석_모두_경고_한_줄을_남긴다() {
        Introduction returned = returnedWithHistory("octo/cat", 1, README_C, CHANGELOG_C);
        String hook = "가".repeat(45);
        llm.defaultBehavior = r -> ScriptedLlmClient.ok(RETURN_JSON.replace("v3.0을 내고 탑10에 돌아왔어요", hook));
        String warning = "AI 글 길이 초과 (octo/cat): hook 45자 > 40자";

        assertThat(LlmAnalyzeStepTest.lengthWarnings(this::runF)).containsExactly(warning);
        assertThat(reload(returned).getHook()).isEqualTo(hook);
        assertThat(LlmAnalyzeStepTest.lengthWarnings(() -> reanalyzer.reanalyze(returned.getId())))
                .containsExactly(warning);
        assertThat(reload(returned).getHook()).isEqualTo(hook);
    }

    /** BE-143: 말투는 지침으로만 부탁하고 서버는 검사하거나 바꾸지 않는다 (DEC-14). */
    @Test
    void BE_143_합니다체로_끝나는_돌아온_소개도_다시_부르지_않고_받은_그대로_저장된다() {
        Introduction returned = returnedWithHistory("octo/cat", 1, README_C, CHANGELOG_C);
        String formal = """
                {"hook":"브라우저 확장을 더했습니다","reason":"브라우저에서 바로 엽니다.","evidenceIds":["readme"]}""";
        llm.defaultBehavior = r -> ScriptedLlmClient.ok(formal);

        runF();

        assertThat(llm.requests).hasSize(1);
        Introduction saved = reload(returned);
        assertThat(saved.getAnalysisStatus()).isEqualTo(AnalysisStatus.DONE);
        assertThat(saved.getHook()).isEqualTo("브라우저 확장을 더했습니다");
        assertThat(saved.getReason()).isEqualTo("브라우저에서 바로 엽니다.");
        assertThat(saved.getAiRawOutput()).isEqualTo(formal);
    }

    @Test
    void 근거가_모두_걸러지면_reason은_null이다() {
        Introduction returned = returnedWithHistory("octo/cat", 1, README_C, CHANGELOG_C);
        llm.defaultBehavior = r -> ScriptedLlmClient.ok("""
                {"hook":"돌아왔어요","reason":"지어낸 이유","evidenceIds":["release:v9.9.9"]}""");

        runF();

        Introduction saved = reload(returned);
        assertThat(saved.getAnalysisStatus()).isEqualTo(AnalysisStatus.DONE);
        assertThat(saved.getHook()).isEqualTo("돌아왔어요");
        assertThat(saved.getReason()).isNull();
        assertThat(saved.getEvidenceIds()).isEqualTo("[]");
        assertThat(saved.getOneLiner()).as("레포 설명이 없으면 최근 공개 전체 소개의 한 줄").isEqualTo("그때의 한 줄");
    }

    @Test
    void 응답을_읽을_수_없거나_호출이_실패하면_AI_FAILED_짧은_소개이고_다시_요청하지_않는다() {
        Introduction noHook = returnedWithHistory("octo/a", 1, README_C, CHANGELOG_C);
        Introduction notObject = returnedWithHistory("octo/b", 2, README_C, CHANGELOG_C);
        Introduction notJson = returnedWithHistory("octo/c", 3, README_C, CHANGELOG_C);
        Introduction thrown = returnedWithHistory("octo/d", 4, README_C, CHANGELOG_C);
        llm.on("octo/a", r -> ScriptedLlmClient.ok("{\"hook\":1,\"reason\":null,\"evidenceIds\":[]}"));
        llm.on("octo/b", r -> ScriptedLlmClient.ok("[]"));
        llm.on("octo/c", r -> ScriptedLlmClient.ok("돌아왔어요"));
        llm.on("octo/d", r -> {
            throw new LlmClientException("연결 끊김");
        });

        runF();

        assertThat(llm.requests).hasSize(4);
        assertThat(List.of(reload(noHook), reload(notObject), reload(notJson), reload(thrown)))
                .allSatisfy(i -> {
                    assertThat(i.getAnalysisStatus()).isEqualTo(AnalysisStatus.FAILED);
                    assertThat(i.getVolume()).isEqualTo(IntroVolume.SHORT);
                    assertThat(i.getShortReason()).isEqualTo(ShortReason.AI_FAILED);
                });
        assertThat(reload(noHook).getAiFailureReason()).isEqualTo("응답을 읽을 수 없음: 문자열 필드가 없음 (hook)");
        assertThat(reload(notObject).getAiFailureReason()).isEqualTo("응답을 읽을 수 없음: JSON 객체가 아님");
        assertThat(reload(notJson).getAiFailureReason()).startsWith("응답을 읽을 수 없음: JSON이 아님 (");
        assertThat(reload(thrown).getAiFailureReason()).isEqualTo("호출 실패: 연결 끊김");
    }

    @Test
    void 계속_있는_레포_행은_AI를_부르지_않고_NOT_REQUIRED_그대로이며_대기열은_순위순이다() {
        DailyRun f = runOn(F);
        Introduction returned = returnedWithHistory("octo/ret", 2, README_C, CHANGELOG_C);
        detail(f, "octo/first1", 1, true, README_A, null);
        intro(f, "octo/first1", 1, IntroVolume.FULL, EntryKind.FIRST, null);
        detail(f, "octo/first3", 3, true, README_A, null);
        intro(f, "octo/first3", 3, IntroVolume.FULL, EntryKind.FIRST, null);
        detail(f, "octo/stay", 4, true, README_A, null);
        Introduction staying = intro(f, "octo/stay", 4, IntroVolume.LINE, EntryKind.STAYING, null);
        llm.on("octo/ret", r -> ScriptedLlmClient.ok(RETURN_JSON));

        runF();

        assertThat(llm.requests)
                .extracting(r -> r.userPrompt()
                        .lines()
                        .filter(l -> l.startsWith("- 이름: "))
                        .findFirst()
                        .orElseThrow())
                .containsExactly("- 이름: octo/first1", "- 이름: octo/ret", "- 이름: octo/first3");
        assertThat(reload(staying).getAnalysisStatus()).isEqualTo(AnalysisStatus.NOT_REQUIRED);
        assertThat(reload(staying).getVolume()).isEqualTo(IntroVolume.LINE);
        assertThat(reload(returned).getAnalysisStatus()).isEqualTo(AnalysisStatus.DONE);
    }

    // ── 목차 이름 (BE-102, 02-architecture.md §2.5) ─────────

    /** 공개된 날의 전체 소개 한 행(목차 이름 포함). */
    Introduction publicFull(LocalDate date, String fullName, int rank, @Nullable String label) {
        DailyRun run = runOn(date);
        Introduction full = intro(run, fullName, rank, IntroVolume.FULL, EntryKind.FIRST, null);
        full.recordAnalysis("예전 제목", label, "예전 한 줄", "쉽게", null, "[]", "{}", clock.instant());
        return introductions.save(full);
    }

    void labelFirstIntro(String fullName, String label) {
        jdbc.update(
                "update introduction set label = ? where planned_volume = 'FULL'"
                        + " and run_id = ? and repo_id = (select id from repository where full_name = ?)",
                label,
                runIdOf(A),
                fullName);
    }

    @Test
    void AI를_부른_날도_변화가_없는_날도_직전_공개_전체_소개의_목차_이름을_저장한다() {
        Introduction unchanged = returnedWithHistory("octo/cat", 1, README_A, CHANGELOG_A);
        jdbc.update("update repo_detail_snapshot set readme = ?, changelog = ?", README_A, CHANGELOG_A);
        Introduction changed = returnedWithHistory("octo/dog", 2, README_C, CHANGELOG_C);
        labelFirstIntro("octo/cat", "고양이 사진첩");
        labelFirstIntro("octo/dog", "강아지 산책 지도");
        LocalDate older = A.minusDays(10);
        publicFull(older, "octo/cat", 1, "더 옛날 이름");
        publicFull(older, "octo/dog", 2, "더 옛날 이름");
        llm.defaultBehavior = r -> ScriptedLlmClient.ok(RETURN_JSON);

        runF();

        assertThat(llm.requests).hasSize(1);
        assertThat(llm.requestFor("octo/dog").userPrompt()).doesNotContain("강아지 산책 지도");
        assertThat(reload(unchanged).getAnalysisStatus()).isEqualTo(AnalysisStatus.NO_CHANGE);
        assertThat(reload(unchanged).getLabel()).isEqualTo("고양이 사진첩");
        assertThat(reload(changed).getAnalysisStatus()).isEqualTo(AnalysisStatus.DONE);
        assertThat(reload(changed).getLabel()).isEqualTo("강아지 산책 지도");

        labelFirstIntro("octo/dog", "다시 분석한 이름");
        assertThat(reanalyzer.reanalyze(changed.getId())).isEqualTo(Reanalyzer.Outcome.DONE);
        assertThat(reload(changed).getLabel()).isEqualTo("다시 분석한 이름");
    }

    @Test
    void 직전_공개_전체_소개에_목차_이름이_없으면_더_옛날_소개에_있어도_null이다() {
        Introduction unchanged = returnedWithHistory("octo/cat", 1, README_A, CHANGELOG_A);
        jdbc.update("update repo_detail_snapshot set readme = ?, changelog = ?", README_A, CHANGELOG_A);
        Introduction changed = returnedWithHistory("octo/dog", 2, README_C, CHANGELOG_C);
        LocalDate older = A.minusDays(10);
        publicFull(older, "octo/cat", 1, "더 옛날 이름");
        publicFull(older, "octo/dog", 2, "더 옛날 이름");
        llm.defaultBehavior = r -> ScriptedLlmClient.ok(RETURN_JSON);

        runF();

        assertThat(reload(unchanged).getAnalysisStatus()).isEqualTo(AnalysisStatus.NO_CHANGE);
        assertThat(reload(unchanged).getLabel()).isNull();
        assertThat(reload(changed).getAnalysisStatus()).isEqualTo(AnalysisStatus.DONE);
        assertThat(reload(changed).getLabel()).isNull();
    }

    @Test
    void 짧은_소개로_끝난_날과_공개되지_않은_날의_목차_이름은_쓰지_않는다() {
        Introduction returned = returnedWithHistory("octo/cat", 1, README_C, CHANGELOG_C);
        labelFirstIntro("octo/cat", "고양이 사진첩");
        Introduction shortened = publicFull(A.plusDays(2), "octo/cat", 1, "짧은 소개 이름");
        jdbc.update("update introduction set final_volume = 'SHORT' where id = ?", shortened.getId());
        Introduction unpublished = publicFull(A.plusDays(3), "octo/cat", 1, "비공개 이름");
        jdbc.update(
                "update daily_run set status = 'ANALYZING' where id = ?",
                unpublished.getRun().getId());
        llm.defaultBehavior = r -> ScriptedLlmClient.ok(RETURN_JSON);

        runF();

        assertThat(reload(returned).getLabel()).isEqualTo("고양이 사진첩");
    }

    @Test
    void 마지막_소개일이_없어_전체_소개로_분석한_다시_돌아온_레포는_AI가_준_목차_이름을_저장한다() {
        publicFull(A, "octo/cat", 1, "예전 이름");
        DailyRun f = runOn(F);
        detail(f, "octo/cat", 1, true, README_A, null);
        Introduction returned = intro(f, "octo/cat", 1, IntroVolume.FULL, EntryKind.RETURNED, null);
        llm.defaultBehavior = r -> ScriptedLlmClient.ok(LlmAnalyzeStepTest.labeled("\"label\":\"새 이름\",", "쉽게"));

        runF();

        assertThat(reload(returned).getVolume()).isEqualTo(IntroVolume.FULL);
        assertThat(reload(returned).getLabel()).isEqualTo("새 이름");
    }

    @Test
    void BE_133_마지막_소개일이_없어_전체_소개로_쓰는_다시_돌아온_레포도_기능_설명이_없으면_AI_FAILED_짧은_소개다() {
        DailyRun f = runOn(F);
        detail(f, "octo/cat", 1, true, README_A, null);
        Introduction returned = intro(f, "octo/cat", 1, IntroVolume.FULL, EntryKind.RETURNED, null);
        llm.defaultBehavior = r -> ScriptedLlmClient.ok(AnalysisVerdictTest.body("[]", AnalysisVerdictTest.OTHERS));

        runF();

        assertThat(llm.requests)
                .singleElement()
                .satisfies(r -> assertThat(r.systemPrompt()).isEqualTo(AnalysisPrompt.SYSTEM_PROMPT));
        Introduction saved = reload(returned);
        assertThat(saved.getVolume()).isEqualTo(IntroVolume.SHORT);
        assertThat(saved.getShortReason()).isEqualTo(ShortReason.AI_FAILED);
        assertThat(saved.getAiFailureReason()).isEqualTo("기능 설명이 없음 (detail.sections)");
    }

    // ── 다시 분석·A4 입력 (F-038, §6.5) ─────────────────────

    @Test
    void 다시_분석은_계속_있는_레포와_변화_없는_RETURN_행이_대상이_아니고_변화_있는_RETURN_행은_다시_돌아온_소개_형식이다() {
        Introduction unchanged = returnedWithHistory("octo/cat", 1, README_A, CHANGELOG_A);
        jdbc.update("update repo_detail_snapshot set readme = ?, changelog = ?", README_A, CHANGELOG_A);
        Introduction changed = returnedWithHistory("octo/dog", 2, README_C, CHANGELOG_C);
        DailyRun f = runOn(F);
        detail(f, "octo/stay", 3, true, README_A, null);
        Introduction staying = intro(f, "octo/stay", 3, IntroVolume.LINE, EntryKind.STAYING, null);
        llm.defaultBehavior = r -> ScriptedLlmClient.ok("돌아왔어요");
        runF();
        Introduction failed = reload(changed);
        assertThat(failed.getVolume()).isEqualTo(IntroVolume.SHORT);
        failed.fixFinalVolume(clock.instant());
        introductions.save(failed);
        LlmRequest sent = llm.requestFor("octo/dog");
        llm.reset();

        assertThat(reanalyzer.availability(staying.getId())).isEqualTo(Reanalyzer.Availability.NOT_ANALYZABLE);
        assertThat(reanalyzer.availability(unchanged.getId())).isEqualTo(Reanalyzer.Availability.NOT_ANALYZABLE);
        assertThat(reanalyzer.availability(changed.getId())).isEqualTo(Reanalyzer.Availability.READY);
        assertThat(reanalyzer.request(staying.getId())).isEmpty();
        assertThat(reanalyzer.request(unchanged.getId())).isEmpty();
        assertThat(reanalyzer.request(changed.getId())).contains(sent);

        llm.defaultBehavior = r -> ScriptedLlmClient.ok(RETURN_JSON);
        assertThat(reanalyzer.reanalyze(changed.getId())).isEqualTo(Reanalyzer.Outcome.DONE);

        assertThat(llm.requests).hasSize(1);
        assertThat(llm.requests.getFirst().systemPrompt()).isEqualTo(AnalysisPrompt.RETURN_SYSTEM_PROMPT);
        Introduction after = reload(changed);
        assertThat(after.getVolume()).isEqualTo(IntroVolume.RETURN);
        assertThat(after.getFinalVolume()).isEqualTo(IntroVolume.RETURN);
        assertThat(after.getShortReason()).isNull();
        assertThat(after.getAnalysisStatus()).isEqualTo(AnalysisStatus.DONE);
        assertThat(after.getHook()).isEqualTo("v3.0을 내고 탑10에 돌아왔어요");
        assertThat(after.getEvidenceIds()).isEqualTo("[\"readme\"]");
        assertThat(after.getOneLiner()).isEqualTo("그때의 한 줄");
        assertThat(after.getAiFailureReason()).isNull();
    }

    // ── 릴리스 기준 시각 (BE-110, gitjoop-docs#342) ──────────

    void fetchedLate(LocalDate runDate, Instant actual) {
        jdbc.update(
                "update repo_detail_snapshot set fetched_at = ?::timestamptz where run_id = ?",
                actual.toString(),
                runIdOf(runDate));
    }

    @Test
    void 지난_날짜로_돌렸을_때_변화가_그날보다_늦은_릴리스뿐이면_AI를_부르지_않고_NO_CHANGE다() {
        Introduction returned = returnedWithHistory("octo/cat", 1, README_A, CHANGELOG_A);
        fetchedLate(F, at(F.plusDays(5), 10));
        release("octo/cat", "v9", at(F.plusDays(1), 0));

        runF();

        assertThat(llm.requests).isEmpty();
        assertThat(reload(returned).getAnalysisStatus()).isEqualTo(AnalysisStatus.NO_CHANGE);
    }

    @Test
    void 바탕_수집을_지난_날짜로_돌렸으면_그날_뒤에_나온_릴리스부터_변화로_본다() {
        returnedWithHistory("octo/cat", 1, README_A, CHANGELOG_A);
        fetchedLate(A, at(A.plusDays(5), 10));
        release("octo/cat", "same-day", at(A, 23));
        release("octo/cat", "next-day", at(A.plusDays(1), 0));
        llm.defaultBehavior = r -> ScriptedLlmClient.ok(RETURN_JSON);

        runF();

        assertThat(llm.requestFor("octo/cat").userPrompt())
                .contains("### next-day", "- release:next-day\n")
                .doesNotContain("same-day");
    }

    /** 그날 안에 돈 배치의 다시 돌아온 소개 입력을 통째로 고정한다. */
    @Test
    void 그날_안에_돌면_다시_돌아온_소개의_입력은_전과_같다() {
        returnedWithHistory("octo/cat", 2, README_A, "## 2.0.0 (2026-12-12)\n- 새 기능\n" + CHANGELOG_A);
        release("octo/cat", "before", at(A, 6));
        release("octo/cat", "after", at(A, 6).plusSeconds(1));
        release("octo/cat", "now", at(F, 6));
        release("octo/cat", "later", at(F, 6).plusSeconds(1));
        llm.defaultBehavior = r -> ScriptedLlmClient.ok(RETURN_JSON);

        runF();

        assertThat(llm.requestFor("octo/cat").userPrompt()).isEqualTo("""
                ## 저장소 기본 정보
                - 이름: octo/cat
                - 오늘 순위: 2위
                - 오늘 받은 스타: 302
                - 총 스타: 20,002 (글에 쓸 때는 20.0k)
                - 마지막 소개일: 2026-12-01 (오늘 기준 12일 전)

                ## 한 문장 설명
                그때의 한 줄

                ## README 바뀐 부분 (마지막 소개일의 상세 수집과 비교, unified diff)
                (바뀐 부분 없음)

                ## CHANGELOG 추가분 (마지막 소개일의 상세 수집 이후)
                <changelog_added>
                ## 2.0.0 (2026-12-12)
                - 새 기능
                </changelog_added>

                ## 릴리스 노트 (마지막 소개일의 상세 수집 이후 나온 정식 릴리스)

                ### now (2026-12-13, 오늘 기준 0일 전)
                <release_note tag="now">
                now 릴리스 노트
                </release_note>

                ### after (2026-12-01, 오늘 기준 12일 전)
                <release_note tag="after">
                after 릴리스 노트
                </release_note>

                ## 근거 ID로 쓸 수 있는 값
                - release:now
                - release:after
                - changelog
                """);
    }
}
