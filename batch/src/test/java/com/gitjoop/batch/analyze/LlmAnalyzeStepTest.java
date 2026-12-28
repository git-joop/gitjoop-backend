package com.gitjoop.batch.analyze;

import static org.assertj.core.api.Assertions.assertThat;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.gitjoop.batch.detail.DetailHistory;
import com.gitjoop.batch.llm.AnalysisUsage;
import com.gitjoop.batch.llm.LlmClientException;
import com.gitjoop.batch.llm.LlmRequest;
import com.gitjoop.batch.llm.LlmResponse;
import com.gitjoop.batch.llm.LocalLlmClient;
import com.gitjoop.core.config.CoreConfiguration;
import com.gitjoop.core.config.GitjoopProperties;
import com.gitjoop.core.intro.AnalysisStatus;
import com.gitjoop.core.intro.DetailDoc;
import com.gitjoop.core.intro.DetailDocJson;
import com.gitjoop.core.intro.IntroVolume;
import com.gitjoop.core.intro.Introduction;
import com.gitjoop.core.intro.IntroductionRepository;
import com.gitjoop.core.intro.ShortReason;
import com.gitjoop.core.port.AlertType;
import com.gitjoop.core.port.OperatorAlertPort;
import com.gitjoop.core.repo.DetailScope;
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
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.SpringBootConfiguration;
import org.springframework.boot.autoconfigure.AutoConfigurationPackage;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;

/**
 * BE-005 수용 기준: AI 분석 단계. 실제 postgres:18(Flyway V1), 기록하는 가짜 LLM, 바꿀 수 있는 Clock으로 확인한다.
 * 동시 호출 수를 1로 두어 비용 한도·마감 순서를 결정적으로 만든다. 동시 호출 경로는 {@link #step(int)}로 따로 만든 단계로 본다.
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
class LlmAnalyzeStepTest {

    static final ZoneId KST = CoreConfiguration.ZONE;

    /** {@code gitjoop.analyze.concurrency}의 설정 기본값. */
    static final int DEFAULT_CONCURRENCY =
            TestGitjoopProperties.bind().analyze().concurrency();

    static final LocalDate DAY1 = LocalDate.of(2026, 11, 24);
    static final LocalDate DAY2 = LocalDate.of(2026, 11, 25);

    @SpringBootConfiguration
    @EnableAutoConfiguration
    @AutoConfigurationPackage(basePackages = "com.gitjoop.core")
    @Import({
        CoreConfiguration.class,
        DetailHistory.class,
        AnalysisInputLoader.class,
        IntroductionResultWriter.class,
        CostLimitAlerter.class,
        LlmAnalyzeStep.class
    })
    static class App {

        @Bean
        ScriptedLlmClient scriptedLlmClient() {
            return new ScriptedLlmClient();
        }

        @Bean
        RecordingAlerts recordingAlerts() {
            return new RecordingAlerts();
        }

        @Bean
        @Primary
        MutableClock testClock() {
            return new MutableClock(Instant.parse("2026-11-23T21:00:00Z"));
        }
    }

    static class RecordingAlerts implements OperatorAlertPort {
        record Sent(AlertType type, LocalDate date, String message) {}

        final List<Sent> sent = new CopyOnWriteArrayList<>();
        volatile int attempts;
        volatile boolean failNext;

        @Override
        public synchronized void sendAlert(AlertType type, LocalDate date, String message) {
            attempts++;
            if (failNext) {
                failNext = false;
                throw new IllegalStateException("보내기 실패");
            }
            sent.add(new Sent(type, date, message));
        }

        @Override
        public void checkConnection() {}
    }

    @Autowired
    LlmAnalyzeStep step;

    @Autowired
    ScriptedLlmClient llm;

    @Autowired
    RecordingAlerts alerts;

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
    EntityManager em;

    @Autowired
    PlatformTransactionManager transactionManager;

    /** 동시 호출 수를 정한 단계 (기본값 {@link #DEFAULT_CONCURRENCY} 경로 확인용). */
    LlmAnalyzeStep step(int concurrency) {
        return step(concurrency, true);
    }

    /** 마감 끄기 설정({@code gitjoop.analyze.deadline-enabled})을 정한 단계. */
    LlmAnalyzeStep step(int concurrency, boolean deadlineEnabled) {
        return step(concurrency, deadlineEnabled, properties.analyze().cancelGrace());
    }

    /** 취소 뒤 정리를 기다리는 시간({@code cancelGrace})까지 정한 단계. */
    LlmAnalyzeStep step(int concurrency, boolean deadlineEnabled, Duration cancelGrace) {
        return new LlmAnalyzeStep(
                llm, inputs, writer, costs, analyzeSettings(concurrency, deadlineEnabled, cancelGrace), clock);
    }

    /** 이 테스트의 설정에서 {@code gitjoop.analyze.*}만 바꾼 설정. */
    static GitjoopProperties analyzeSettings(int concurrency, boolean deadlineEnabled, Duration cancelGrace) {
        return TestGitjoopProperties.bind(
                "gitjoop.analyze.concurrency=" + concurrency,
                "gitjoop.analyze.deadline-enabled=" + deadlineEnabled,
                "gitjoop.analyze.cancel-grace=" + cancelGrace.toMillis() + "ms");
    }

    @BeforeEach
    void cleanUp() {
        new DatabaseCleaner(jdbc).clean();
        llm.reset();
        alerts.sent.clear();
        alerts.attempts = 0;
        alerts.failNext = false;
    }

    // ── 도우미 ──────────────────────────────────────────────

    /** 그날 수집(05:00)·상세 수집(06:00)이 끝난 run. 시계는 06:30. */
    DailyRun run(LocalDate date) {
        clock.set(date, LocalTime.of(5, 0));
        DailyRun run = runs.save(new DailyRun(date, DailyRunStatus.ANALYZING, clock.instant()));
        snapshots.save(new TrendingSnapshot(run, TrendingPeriod.DAILY, true, 25, clock.instant()));
        clock.set(date, LocalTime.of(6, 30));
        return run;
    }

    Repo repo(String fullName) {
        String[] parts = fullName.split("/", -1);
        return repos.findByFullName(fullName).orElseGet(() -> {
            Repo repo = new Repo(parts[0], parts[1], DAY1, clock.instant());
            repo.setGithubCreatedAt(Instant.parse("2026-11-18T03:00:00Z"));
            return repos.save(repo);
        });
    }

    /** 오늘 목록 항목 + 성공한 상세 수집(06:00) + 대기 중인 전체 소개 행. */
    Introduction pending(
            DailyRun run, String fullName, int rank, Integer previousRank, Consumer<RepoDetailSnapshot> detail) {
        Repo repo = repo(fullName);
        TrendingSnapshot snapshot = snapshots.findByRun(run).orElseThrow();
        entries.save(new TrendingEntry(snapshot, repo, rank, fullName + " 설명", "Rust", 50_000 + rank, 1_000 + rank));
        RepoDetailSnapshot d = new RepoDetailSnapshot(
                repo,
                run,
                DetailScope.FULL,
                true,
                ZonedDateTime.of(run.getRunDate().atTime(6, 0), KST).toInstant());
        d.setReadme("# " + fullName + "\nREADME 본문");
        detail.accept(d);
        details.save(d);
        Introduction intro = new Introduction(run, repo, rank, IntroVolume.FULL, clock.instant());
        intro.setTop10(true);
        intro.setPreviousRank(previousRank);
        return introductions.save(intro);
    }

    Introduction pending(DailyRun run, String fullName, int rank) {
        return pending(run, fullName, rank, null, d -> {});
    }

    void release(String fullName, String tag, String publishedAt) {
        releases.save(new Release(
                repo(fullName), tag, tag, tag + " 릴리스 노트", null, Instant.parse(publishedAt), clock.instant()));
    }

    Introduction reload(Introduction intro) {
        return introductions.findById(intro.getId()).orElseThrow();
    }

    static LlmResponse costing(long inputTokens) {
        return new LlmResponse(ScriptedLlmClient.VALID, LlmResponse.StopReason.END_TURN, inputTokens, 0);
    }

    // ── 입력 (planning/03 §4.4) ────────────────────────────

    @Test
    void 직전_상세_수집이_없으면_바뀐_부분_없이_최근_릴리스_3개가_들어가고_첫날은_순위_변화가_없다() {
        DailyRun run = run(DAY1);
        pending(run, "octo/cat", 3);
        release("octo/cat", "v4.0.0", "2026-11-20T00:00:00Z");
        release("octo/cat", "v3.0.0", "2026-11-10T00:00:00Z");
        release("octo/cat", "v2.0.0", "2026-10-01T00:00:00Z");
        release("octo/cat", "v1.0.0", "2026-09-01T00:00:00Z");

        step.run(run.getId());

        LlmRequest request = llm.requestFor("octo/cat");
        assertThat(request.userPrompt())
                .contains(
                        "- 오늘 순위: 3위",
                        "- 직전 순위: 없음 (순위 변화 없음)",
                        "- 설명: octo/cat 설명",
                        "- 주 언어: Rust",
                        "- 오늘 받은 스타: 1,003",
                        "- 총 스타: 50,003",
                        "- GitHub 생성일: 2026-11-18 (오늘 기준 6일 전)",
                        "## README\n<readme>\n# octo/cat\nREADME 본문\n</readme>",
                        "최근 정식 릴리스 최대 3개",
                        "### v4.0.0",
                        "### v3.0.0",
                        "### v2.0.0",
                        "v4.0.0 릴리스 노트")
                .doesNotContain(
                        "v1.0.0", "README 바뀐 부분", "CHANGELOG 추가분", "- readme", "- release:", "14일보다 오래된", "▲", "▼");
        // 연속 탑10 일수는 planning/03 §4.4에서 빠졌다 (gitjoop-docs 86ca320)
        assertThat(request.userPrompt()).doesNotContain("연속", "탑10 일수");
        assertReasonRequestedWithoutChangeSummary(request);
    }

    @Test
    void 직전_상세_수집이_있으면_바뀐_부분_추가분_새_릴리스가_들어간다() {
        DailyRun day1 = run(DAY1);
        pending(day1, "octo/cat", 5);
        DailyRun day2 = run(DAY2);
        pending(day2, "octo/cat", 2, 5, d -> {
            d.setReadmeDiff("--- README (직전)\n+++ README (오늘)\n+새 기능 설명");
            d.setChangelogAdded("## 2.0.0\n- 새 기능");
        });
        release("octo/cat", "v1.0.0", "2026-11-01T00:00:00Z"); // 직전 상세 수집 전
        release("octo/cat", "v2.0.0", "2026-11-24T12:00:00Z"); // 직전(11/24 06:00) 이후 ~ 오늘 06:00

        step.run(day2.getId());

        LlmRequest request = llm.requestFor("octo/cat");
        assertThat(request.userPrompt())
                .contains(
                        "- 직전 순위: 5위 (순위 변화: ▲3)",
                        "## README 바뀐 부분 (직전 상세 수집과 비교, unified diff)\n<readme_diff>\n--- README (직전)",
                        "+새 기능 설명",
                        "## CHANGELOG 추가분 (직전 상세 수집 이후)\n<changelog_added>\n## 2.0.0\n- 새 기능\n</changelog_added>",
                        "직전 상세 수집 이후 나온 새 정식 릴리스",
                        "### v2.0.0",
                        "\n- 쓸 수 있음 (")
                .doesNotContain("v1.0.0", "근거 ID");
        assertReasonRequestedWithoutChangeSummary(request);
    }

    @Test
    void 어제도_소개한_레포도_같은_전체_소개_형식으로_요청되고_changeSummary를_저장하지_않는다() {
        DailyRun day1 = run(DAY1);
        Introduction yesterday = pending(day1, "octo/cat", 1);
        step.run(day1.getId());
        assertThat(reload(yesterday).getAnalysisStatus()).isEqualTo(AnalysisStatus.DONE);

        DailyRun day2 = run(DAY2);
        Introduction today = pending(day2, "octo/cat", 1, 1, d -> {});
        Introduction fresh = pending(day2, "octo/dog", 2);
        step.run(day2.getId());

        List<LlmRequest> day2Requests = llm.requests.subList(1, 3);
        assertThat(day2Requests).allSatisfy(r -> {
            assertThat(r.systemPrompt()).isEqualTo(AnalysisPrompt.SYSTEM_PROMPT);
            assertThat(r.jsonSchema()).isEqualTo(AnalysisPrompt.JSON_SCHEMA);
            assertReasonRequestedWithoutChangeSummary(r);
        });
        assertThat(llm.requestFor("octo/cat").userPrompt()).contains("- 직전 순위: 1위 (순위 변화: 변화 없음)");
        for (Introduction intro : List.of(reload(today), reload(fresh))) {
            assertThat(intro.getVolume()).isEqualTo(IntroVolume.FULL);
            assertThat(intro.getAnalysisStatus()).isEqualTo(AnalysisStatus.DONE);
        }
    }

    static void assertReasonRequestedWithoutChangeSummary(LlmRequest request) {
        assertThat(request.jsonSchema())
                .contains("\"reason\"")
                .contains(
                        "\"required\": [\"hook\", \"label\", \"oneLiner\", \"easyExplanation\", \"reason\", \"detail\"]")
                .doesNotContain("evidenceIds");
        assertThat(request.systemPrompt()).contains("- reason:");
        assertThat(request.systemPrompt() + request.jsonSchema() + request.userPrompt())
                .doesNotContainIgnoringCase("changeSummary")
                .doesNotContain("change_summary");
    }

    // ── 저장 ───────────────────────────────────────────────

    @Test
    void 새_릴리스가_7개면_최신_5개만_넣고_근거_ID를_돌려줘도_저장하지_않는다() {
        DailyRun day1 = run(DAY1);
        pending(day1, "octo/cat", 4);
        DailyRun day2 = run(DAY2);
        Introduction intro = pending(day2, "octo/cat", 2, 4, d -> {});
        // 직전(11/24 06:00) 이후 ~ 오늘(11/25 06:00) 새 릴리스 7개. 일부러 발행일 순서와 다르게 저장한다.
        release("octo/cat", "v1.6.0", "2026-11-24T08:00:00Z");
        release("octo/cat", "v1.1.0", "2026-11-24T01:00:00Z");
        release("octo/cat", "v1.7.0", "2026-11-24T09:00:00Z");
        release("octo/cat", "v1.2.0", "2026-11-24T02:00:00Z");
        release("octo/cat", "v1.5.0", "2026-11-24T07:00:00Z");
        release("octo/cat", "v1.3.0", "2026-11-24T05:00:00Z");
        release("octo/cat", "v1.4.0", "2026-11-24T06:00:00Z");
        llm.on("octo/cat", r -> new LlmResponse("""
                {"hook":"h","oneLiner":"o","easyExplanation":"e","reason":"r",
                 "evidenceIds":["release:v1.2.0","release:v1.7.0","release:v1.3.0","release:v1.1.0"],
                 "detail":{"overview":["d"],"sections":[{"title":"이렇게 써요","blocks":[{"type":"paragraph","text":"명령 하나로 시작해요"}]}],"extras":[],"recentChanges":[],"who":[],"notes":[]}}""", LlmResponse.StopReason.END_TURN, 10, 10));

        step.run(day2.getId());

        String prompt = llm.requestFor("octo/cat").userPrompt();
        assertThat(prompt)
                .contains(
                        "최신 릴리스 5개만 넣었어요. 전체 7개", "### v1.7.0", "### v1.6.0", "### v1.5.0", "### v1.4.0", "### v1.3.0")
                .doesNotContain("v1.2.0", "v1.1.0");
        assertThat(reload(intro).getEvidenceIds()).isEqualTo("[]");
        assertThat(reload(intro).getReason()).isEqualTo("r");
    }

    @Test
    void 응답을_전체_소개로_저장하고_근거_ID는_비운다() {
        DailyRun day1 = run(DAY1);
        pending(day1, "octo/cat", 4);
        DailyRun day2 = run(DAY2);
        Introduction intro = pending(day2, "octo/cat", 2, 4, d -> d.setReadmeDiff("+바뀜"));
        release("octo/cat", "v1.0.0", "2026-11-01T00:00:00Z");
        release("octo/cat", "v2.0.0", "2026-11-24T12:00:00Z");
        String body = """
                {"hook":"v2.0 하나로 2계단 올랐어요","oneLiner":"한 줄","easyExplanation":"쉽게","reason":"v2.0에서 새 기능이 생겼어요.",
                 "evidenceIds":["release:v2.0.0","readme","changelog","release:v1.0.0","release:v9.9.9","issue:1","readme"],
                 "detail":{"overview":["자세히"],"sections":[{"title":"이렇게 써요","blocks":[{"type":"paragraph","text":"명령 하나로 시작해요"}]}],"extras":[],"recentChanges":[],"who":[],"notes":[]}}""";
        llm.on("octo/cat", r -> new LlmResponse(body, LlmResponse.StopReason.END_TURN, 2_000, 1_000));

        step.run(day2.getId());

        Introduction saved = reload(intro);
        assertThat(saved.getVolume()).isEqualTo(IntroVolume.FULL);
        assertThat(saved.getAnalysisStatus()).isEqualTo(AnalysisStatus.DONE);
        assertThat(saved.getShortReason()).isNull();
        assertThat(saved.getHook()).isEqualTo("v2.0 하나로 2계단 올랐어요");
        assertThat(saved.getOneLiner()).isEqualTo("한 줄");
        assertThat(saved.getEasyExplanation()).isEqualTo("쉽게");
        assertThat(saved.getReason()).isEqualTo("v2.0에서 새 기능이 생겼어요.");
        assertThat(saved.getDetail()).isNull();
        assertThat(DetailDocJson.read(saved.getDetailDoc()))
                .contains(new DetailDoc(
                        DetailDoc.BLOCKS,
                        List.of(
                                DetailDoc.Section.of("어떤 프로젝트인가요", List.of("자세히"), null),
                                DetailDoc.Section.of("이렇게 써요", List.of("명령 하나로 시작해요"), null))));
        assertThat(saved.getEvidenceIds()).isEqualTo("[]");
        assertThat(saved.getEvidenceText()).isNull();
        assertThat(saved.getInputTokens()).isEqualTo(2_000);
        assertThat(saved.getOutputTokens()).isEqualTo(1_000);
        // 2000 × $4/M + 1000 × $20/M = 0.008 + 0.02
        assertThat(saved.getCostUsd()).isEqualByComparingTo("0.028");
        assertThat(saved.getAnalyzedAt()).isNotNull();
        // AI 원본 출력·실패 이유 (F-036)
        assertThat(saved.getAiRawOutput()).isEqualTo(body);
        assertThat(saved.getAiFailureReason()).isNull();
    }

    /** BE-102: 목차 이름과 빈 줄로 나눈 쉬운 설명은 받은 그대로 저장한다 (01-backend-setup.md §5.1). */
    @Test
    void 목차_이름과_두_문단_쉬운_설명은_빈_줄까지_그대로_저장된다() {
        DailyRun run = run(DAY1);
        Introduction intro = pending(run, "octo/cat", 1);
        llm.on(
                "octo/cat",
                r -> ScriptedLlmClient.ok(labeled("\"label\":\"가벼운 Teams 대체 앱\",", "회의할 때 켜 둬요.\\n\\n할 일을 뽑아 줘요.")));

        step.run(run.getId());

        Introduction saved = reload(intro);
        assertThat(saved.getVolume()).isEqualTo(IntroVolume.FULL);
        assertThat(saved.getLabel()).isEqualTo("가벼운 Teams 대체 앱");
        assertThat(saved.getEasyExplanation()).isEqualTo("회의할 때 켜 둬요.\n\n할 일을 뽑아 줘요.");
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "\"label\":null,", "\"label\":7,", "\"label\":\" \\n \","})
    void 목차_이름이_없거나_쓸_수_없어도_전체_소개로_저장되고_목차_이름만_null이다(String labelField) {
        DailyRun run = run(DAY1);
        Introduction intro = pending(run, "octo/cat", 1);
        llm.on("octo/cat", r -> ScriptedLlmClient.ok(labeled(labelField, "한 문단이에요.")));

        step.run(run.getId());

        Introduction saved = reload(intro);
        assertThat(saved.getVolume()).isEqualTo(IntroVolume.FULL);
        assertThat(saved.getAnalysisStatus()).isEqualTo(AnalysisStatus.DONE);
        assertThat(saved.getShortReason()).isNull();
        assertThat(saved.getLabel()).isNull();
        assertThat(saved.getEasyExplanation()).isEqualTo("한 문단이에요.");
    }

    static String labeled(String labelField, String easyExplanation) {
        return """
                {"hook":"제목",%s"oneLiner":"한 줄","easyExplanation":"%s","reason":null,"detail":{"overview":["자세히"],"sections":[{"title":"이렇게 써요","blocks":[{"type":"paragraph","text":"명령 하나로 시작해요"}]}],"extras":[],"recentChanges":[],"who":[],"notes":[]}}""".formatted(labelField, easyExplanation);
    }

    @Test
    void AI가_다른_점을_찾지_못해_reason이_null이면_null로_저장된다() {
        DailyRun run = run(DAY1);
        Introduction intro = pending(run, "octo/cat", 1);

        step.run(run.getId());

        assertThat(reload(intro).getAnalysisStatus()).isEqualTo(AnalysisStatus.DONE);
        assertThat(reload(intro).getReason()).isNull();
        assertThat(reload(intro).getEvidenceIds()).isEqualTo("[]");
    }

    @Test
    void BE_123_릴리스도_변화도_없는_레포의_reason도_저장되고_근거_ID는_비어_있다() {
        DailyRun run = run(DAY1);
        Introduction intro = pending(run, "octo/cat", 1);
        llm.on("octo/cat", r -> ScriptedLlmClient.ok(withReason("검토할 파일을 정해진 로직이 골라요.")));

        step.run(run.getId());

        Introduction saved = reload(intro);
        assertThat(saved.getAnalysisStatus()).isEqualTo(AnalysisStatus.DONE);
        assertThat(saved.getReason()).isEqualTo("검토할 파일을 정해진 로직이 골라요.");
        assertThat(saved.getEvidenceIds()).isEqualTo("[]");
        assertThat(saved.getEvidenceText()).isNull();
    }

    // ── 레포 문서 (BE-123, 01-backend-setup.md §5.1) ───────

    void docs(DailyRun run, String fullName, String... pathsAndContents) {
        RepoDetailSnapshot snapshot = details.findAll().stream()
                .filter(s -> s.getRun().getId().equals(run.getId())
                        && s.getRepo().getId().equals(repo(fullName).getId()))
                .findFirst()
                .orElseThrow();
        // 저장 순서와 다르게 넣어 position으로 읽는지 본다
        for (int i = pathsAndContents.length / 2; i >= 1; i--) {
            documents.save(new RepoDetailDocument(
                    snapshot, i, RepoDocumentKind.START, pathsAndContents[2 * i - 2], pathsAndContents[2 * i - 1]));
        }
    }

    @Test
    void BE_123_저장된_문서_3개가_저장_순서대로_README_다음에_들어가고_8000자를_넘으면_앞만_들어간다() {
        pending(run(DAY1), "octo/cat", 4);
        DailyRun day2 = run(DAY2);
        pending(day2, "octo/cat", 2, 4, d -> d.setReadmeDiff("+바뀜"));
        docs(runs.findByRunDate(DAY1).orElseThrow(), "octo/cat", "docs/old.md", "어제 문서");
        docs(
                day2,
                "octo/cat",
                "docs/z-first.md",
                "가".repeat(8_000) + "나".repeat(10),
                "docs/a-second.md",
                "둘째 문서",
                "ARCHITECTURE.md",
                "셋째 문서");

        step.run(day2.getId());

        assertThat(llm.requestFor("octo/cat").userPrompt())
                .contains("</readme>\n\n## 저장소 문서 (3개)\n\n### docs/z-first.md\n<repo_doc path=\"docs/z-first.md\">\n"
                        + "가".repeat(8_000)
                        + "\n</repo_doc>\n(글이 길어 앞 8000자만 넣었어요. 전체 8010자)\n\n"
                        + "### docs/a-second.md\n<repo_doc path=\"docs/a-second.md\">\n둘째 문서\n</repo_doc>\n\n"
                        + "### ARCHITECTURE.md\n<repo_doc path=\"ARCHITECTURE.md\">\n셋째 문서\n</repo_doc>\n\n"
                        + "## README 바뀐 부분")
                .doesNotContain("나나", "어제 문서");
    }

    @Test
    void BE_123_저장된_문서가_없으면_레포_문서_절이_없다() {
        DailyRun run = run(DAY1);
        pending(run, "octo/cat", 1);

        step.run(run.getId());

        assertThat(llm.requestFor("octo/cat").userPrompt()).doesNotContain("저장소 문서", "repo_doc");
    }

    // ── 릴리스 14일 기준과 길이 로그 (BE-108, F-051) ──────

    /** DAY1(11/24) 기준 14일 전 v2, 15일 전 v1. */
    void releasesAround14Days(String fullName) {
        release(fullName, "v2", "2026-11-10T03:00:00Z");
        release(fullName, "v1", "2026-11-09T03:00:00Z");
    }

    static String withReason(String reason) {
        return FULL_DETAIL.replace("\"reason\":null", "\"reason\":\"" + reason + "\"");
    }

    static List<String> titles(Introduction intro) {
        return DetailDocJson.read(intro.getDetailDoc()).orElseThrow().sections().stream()
                .map(DetailDoc.Section::title)
                .toList();
    }

    @Test
    void BE_123_14일보다_오래된_릴리스만_있어도_며칠_전인지와_함께_입력에_들어가고_reason과_최근에_바뀐_점을_저장한다() {
        DailyRun run = run(DAY1);
        Introduction old = pending(run, "octo/old", 1);
        Introduction none = pending(run, "octo/none", 2);
        releasesAround14Days("octo/old");
        llm.defaultBehavior = r -> ScriptedLlmClient.ok(withReason("다른 점"));

        step.run(run.getId());

        assertThat(llm.requestFor("octo/old").userPrompt())
                .contains("### v2 (2026-11-10, 오늘 기준 14일 전)", "### v1 (2026-11-09, 오늘 기준 15일 전)", "\n- 쓸 수 있음 (")
                .doesNotContain("근거 ID", "14일보다 오래된");
        assertThat(titles(reload(old))).contains("최근에 바뀐 점");
        assertThat(llm.requestFor("octo/none").userPrompt()).contains("\n- 쓰지 않음: ");
        assertThat(titles(reload(none))).doesNotContain("최근에 바뀐 점");
        for (Introduction saved : List.of(reload(old), reload(none))) {
            assertThat(saved.getReason()).isEqualTo("다른 점");
            assertThat(saved.getEvidenceIds()).isEqualTo("[]");
        }
    }

    // ── CHANGELOG 최근 항목 (BE-110, F-052) ────────────────

    /** DAY1(11/24) 기준 14일 전 2.1.0, 15일 전 2.0.0. */
    static final String CHANGELOG_AROUND_14_DAYS = """
            # Changelog

            ## [2.1.0] - 2026-11-10
            - 새 기능

            ## [2.0.0] - 2026-11-09
            - 옛 기능
            """;

    @Test
    void BE_110_직전_상세_수집이_없으면_CHANGELOG의_14일_이내_항목만_입력이_되고_바뀐_점을_저장한다() {
        DailyRun run = run(DAY1);
        Introduction recent = pending(run, "octo/new", 1, null, d -> d.setChangelog(CHANGELOG_AROUND_14_DAYS));
        llm.on("octo/new", r -> ScriptedLlmClient.ok(FULL_DETAIL));

        step.run(run.getId());

        assertThat(llm.requestFor("octo/new").userPrompt())
                .contains("### 2.1.0 (2026-11-10, 오늘 기준 14일 전)\n<changelog_entry>\n- 새 기능\n</changelog_entry>")
                .doesNotContain("2.0.0", "옛 기능", "changelog:");
        assertThat(titles(reload(recent))).contains("최근에 바뀐 점");
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "## 2.0.0 (2026-11-09)\n- 15일 전", "## 2.0.0\n- 날짜 없음"})
    void BE_110_넘길_CHANGELOG_항목이_없으면_절이_없다(String changelog) {
        DailyRun run = run(DAY1);
        pending(run, "octo/cat", 1, null, d -> d.setChangelog(changelog.isEmpty() ? null : changelog));

        step.run(run.getId());

        assertThat(llm.requestFor("octo/cat").userPrompt())
                .doesNotContain("## CHANGELOG 최근 항목", "changelog:")
                .contains("\n- 쓰지 않음: ");
    }

    @Test
    void BE_110_직전_상세_수집이_있으면_CHANGELOG_최근_항목을_넣지_않고_추가분만_넣는다() {
        pending(run(DAY1), "octo/cat", 4);
        DailyRun day2 = run(DAY2);
        pending(day2, "octo/cat", 2, 4, d -> {
            d.setChangelog(CHANGELOG_AROUND_14_DAYS.replace("2026-11-10", "2026-11-24"));
            d.setChangelogAdded("- 새 기능");
        });

        step.run(day2.getId());

        assertThat(llm.requestFor("octo/cat").userPrompt())
                .contains("<changelog_added>\n- 새 기능\n</changelog_added>")
                .doesNotContain("## CHANGELOG 최근 항목", "changelog_entry", "changelog:");
    }

    // ── 릴리스 기준 시각 (BE-110, gitjoop-docs#342) ──────────

    @Test
    void BE_110_지난_날짜를_돌리면_그날보다_늦은_릴리스가_입력에_없다() {
        DailyRun run = run(DAY1);
        pending(run, "octo/cat", 1);
        fetchedAt(DAY1, "2026-11-29T01:00:00Z");
        release("octo/cat", "v9", "2026-11-27T03:00:00Z");
        release("octo/cat", "v8", "2026-11-20T03:00:00Z");
        release("octo/cat", "v7", "2026-11-10T03:00:00Z");
        release("octo/cat", "v6", "2026-10-01T03:00:00Z");

        step.run(run.getId());

        assertThat(llm.requestFor("octo/cat").userPrompt())
                .contains(
                        "### v8 (2026-11-20, 오늘 기준 4일 전)",
                        "### v7 (2026-11-10, 오늘 기준 14일 전)",
                        "### v6 (2026-10-01, 오늘 기준 54일 전)")
                .doesNotContain("v9", "기준 -");
    }

    @Test
    void BE_110_지난_날짜의_마지막_초_릴리스는_0일_전으로_들어가고_다음_날_0시_릴리스는_빠진다() {
        DailyRun run = run(DAY1);
        pending(run, "octo/cat", 1);
        fetchedAt(DAY1, "2026-11-29T01:00:00Z");
        release("octo/cat", "last-second", "2026-11-24T14:59:59Z");
        release("octo/cat", "next-day", "2026-11-24T15:00:00Z");

        step.run(run.getId());

        assertThat(llm.requestFor("octo/cat").userPrompt())
                .contains("### last-second (2026-11-24, 오늘 기준 0일 전)")
                .doesNotContain("next-day");
    }

    void fetchedAt(LocalDate runDate, String instant) {
        jdbc.update(
                "update repo_detail_snapshot set fetched_at = ?::timestamptz"
                        + " where run_id = (select id from daily_run where run_date = ?)",
                instant,
                runDate);
    }

    /** 그날 안에 돈 배치의 새 소개 입력을 통째로 고정한다. "최근에 바뀐 점" 절은 BE-110이 문구를 바꿔 뺀다. */
    @Test
    void BE_110_그날_안에_돌면_직전_상세_수집이_있는_레포의_입력은_전과_같다() {
        pending(run(DAY1), "octo/cat", 4);
        DailyRun day2 = run(DAY2);
        pending(day2, "octo/cat", 2, 4, d -> {
            d.setReadmeDiff("+바뀜");
            d.setChangelog("## 2.1.0 (2026-11-24)\n- 새 기능");
            d.setChangelogAdded("- 새 기능");
        });
        release("octo/cat", "before", "2026-11-23T21:00:00Z"); // DAY1 수집 시각
        release("octo/cat", "after", "2026-11-23T21:00:01Z");
        release("octo/cat", "now", "2026-11-24T21:00:00Z"); // DAY2 수집 시각
        release("octo/cat", "later", "2026-11-24T21:00:01Z");

        step.run(day2.getId());

        assertThat(llm.requestFor("octo/cat").userPrompt()).startsWith("""
                ## 저장소 기본 정보
                - 이름: octo/cat
                - 오늘 순위: 2위
                - 직전 순위: 4위 (순위 변화: ▲2)
                - 설명: octo/cat 설명
                - 주 언어: Rust
                - 오늘 받은 스타: 1,002
                - 총 스타: 50,002 (글에 쓸 때는 50.0k)
                - GitHub 생성일: 2026-11-18 (오늘 기준 7일 전)

                ## README
                <readme>
                # octo/cat
                README 본문
                </readme>

                ## README 바뀐 부분 (직전 상세 수집과 비교, unified diff)
                <readme_diff>
                +바뀜
                </readme_diff>

                ## CHANGELOG 추가분 (직전 상세 수집 이후)
                <changelog_added>
                - 새 기능
                </changelog_added>

                ## 릴리스 노트 (직전 상세 수집 이후 나온 새 정식 릴리스)

                ### now (2026-11-25, 오늘 기준 0일 전)
                <release_note tag="now">
                now 릴리스 노트
                </release_note>

                ### after (2026-11-24, 오늘 기준 1일 전)
                <release_note tag="after">
                after 릴리스 노트
                </release_note>

                ## 자세한 분석의 "최근에 바뀐 점"
                """);
    }

    static String sized(String hook, String label, String oneLiner) {
        return FULL_DETAIL
                .replace("\"hook\":\"제목\"", "\"hook\":\"" + hook + "\",\"label\":\"" + label + "\"")
                .replace("\"oneLiner\":\"한 줄\"", "\"oneLiner\":\"" + oneLiner + "\"");
    }

    /** 저장하는 동안 남은 {@code AI 글 길이 초과} 경고. */
    static List<String> lengthWarnings(Runnable action) {
        Logger logger = (Logger) LoggerFactory.getLogger(IntroductionResultWriter.class);
        ListAppender<ILoggingEvent> logs = new ListAppender<>();
        logs.start();
        logger.addAppender(logs);
        try {
            action.run();
        } finally {
            logger.detachAppender(logs);
        }
        return logs.list.stream()
                .filter(e -> e.getLevel() == Level.WARN)
                .map(ILoggingEvent::getFormattedMessage)
                .toList();
    }

    @Test
    void BE_108_길이를_넘긴_칸도_그대로_저장하고_칸마다_경고_한_줄을_남긴다() {
        DailyRun run = run(DAY1);
        Introduction intro = pending(run, "octo/long", 1);
        String hook = "가".repeat(45);
        String label = "나".repeat(30);
        String oneLiner = "다".repeat(60);
        llm.on("octo/long", r -> ScriptedLlmClient.ok(sized(hook, label, oneLiner)));

        List<String> warnings = lengthWarnings(() -> step.run(run.getId()));

        Introduction saved = reload(intro);
        assertThat(saved.getVolume()).isEqualTo(IntroVolume.FULL);
        assertThat(saved.getAnalysisStatus()).isEqualTo(AnalysisStatus.DONE);
        assertThat(saved.getHook()).isEqualTo(hook);
        assertThat(saved.getLabel()).isEqualTo(label);
        assertThat(saved.getOneLiner()).isEqualTo(oneLiner);
        assertThat(llm.requests).hasSize(1);
        assertThat(warnings)
                .containsExactly(
                        "AI 글 길이 초과 (octo/long): hook 45자 > 40자",
                        "AI 글 길이 초과 (octo/long): label 30자 > 25자",
                        "AI 글 길이 초과 (octo/long): oneLiner 60자 > 50자");
    }

    /** 앞뒤 공백은 빼고, 띄어쓰기는 넣고, 그림 문자는 코드 포인트 하나로 센다. */
    @Test
    void BE_108_길이가_기준과_같으면_경고가_없다() {
        DailyRun run = run(DAY1);
        pending(run, "octo/fit", 1);
        llm.on(
                "octo/fit",
                r -> ScriptedLlmClient.ok(sized("  " + "😀".repeat(40) + "  ", "가 ".repeat(12) + "가", "다".repeat(50))));

        assertThat(lengthWarnings(() -> step.run(run.getId()))).isEmpty();
    }

    /** BE-131: 비용은 실패가 아닌 응답과 같이 토큰 수로 남는다 (02-architecture.md §6.6 ③). */
    @ParameterizedTest
    @ValueSource(strings = {"[]", "[\" \"]", "[\"\",\"\\n \\n\"]"})
    void BE_131_who에_남은_글이_없으면_그_소제목_없이_전체_소개로_저장하고_경고_한_줄을_남긴다(String who) {
        Introduction intro = changedIntro("octo/cat");
        llm.on("octo/cat", r -> ScriptedLlmClient.ok(withWho(who)));

        List<String> warnings = lengthWarnings(() -> step.run(intro.getRun().getId()));

        Introduction saved = reload(intro);
        assertThat(saved.getVolume()).isEqualTo(IntroVolume.FULL);
        assertThat(saved.getAnalysisStatus()).isEqualTo(AnalysisStatus.DONE);
        assertThat(titles(saved))
                .containsExactly("어떤 프로젝트인가요", "봇에게 일을 맡겨요", "무엇이 다른가요", "이런 것도 돼요", "최근에 바뀐 점", "알아 둘 점");
        assertThat(saved.getCostUsd()).isEqualByComparingTo("0.014"); // 1000 × $4/M + 500 × $20/M
        assertThat(warnings).containsExactly("AI 글 빠짐 (octo/cat): detail.who");
    }

    @Test
    void BE_131_who_칸이_없거나_배열이_아니면_AI_FAILED_짧은_소개이고_경고는_없다() {
        DailyRun run = run(DAY1);
        Introduction missing = pending(run, "fail/missing", 1);
        Introduction text = pending(run, "fail/text", 2);
        llm.on("fail/missing", r -> ScriptedLlmClient.ok(FULL_DETAIL.replace("\"who\":", "\"whom\":")));
        llm.on("fail/text", r -> ScriptedLlmClient.ok(withWho("\"글\"")));

        assertThat(lengthWarnings(() -> step.run(run.getId()))).isEmpty();

        assertThat(List.of(reload(missing), reload(text))).allSatisfy(saved -> {
            assertThat(saved.getVolume()).isEqualTo(IntroVolume.SHORT);
            assertThat(saved.getShortReason()).isEqualTo(ShortReason.AI_FAILED);
            assertThat(saved.getAiFailureReason()).isEqualTo("응답을 읽을 수 없음: detail 형식이 아님 (detail.who)");
        });
    }

    static String withWho(String who) {
        String changed = FULL_DETAIL.replace("[\"에이전트를 운영하는 팀에 맞아요\"]", who);
        assertThat(changed).isNotEqualTo(FULL_DETAIL);
        return changed;
    }

    // ── 자세한 분석 소제목 형식 (BE-043, 02-architecture.md §6.6) ──

    static final String FULL_DETAIL = """
            {"hook":"제목","oneLiner":"한 줄","easyExplanation":"쉽게","reason":null,"detail":{
               "overview":["**v2** <script>x</script> `a`"],
               "sections":[
                 {"title":"봇에게 일을 맡겨요","blocks":[
                  {"type":"paragraph","text":"설치해요"},
                  {"type":"flow","steps":[{"name":"설치","description":"`pip install x`"},{"name":" ","description":" "}]},
                  {"type":"code","text":"$ x run"},
                  {"type":"paragraph","text":"끝나면 알려 줘요"}]},
                 {"title":"빈 소제목","blocks":[{"type":"list","items":[" "]},{"type":"flow","steps":[]}]},
                 {"title":"무엇이 다른가요","blocks":[
                  {"type":"columns","style":"compare","caption":"","columns":[{"name":"전","lines":["느림"]}],"result":""}]}],
               "extras":["자막도 만들어요"],
               "recentChanges":[{"version":"v2","date":"2026-11-24","items":["새 릴리스가 나왔어요"]}],
               "who":["에이전트를 운영하는 팀에 맞아요"],
               "notes":["아직 베타예요"]}}""";

    Introduction changedIntro(String fullName) {
        DailyRun day1 = run(DAY1);
        pending(day1, fullName, 4);
        DailyRun day2 = run(DAY2);
        return pending(day2, fullName, 2, 4, d -> d.setReadmeDiff("+바뀜"));
    }

    @Test
    void BE_043_변화가_있는_입력의_정상_응답은_소제목과_블록_순서대로_버전_2로_detail_doc에_저장되고_detail은_null이다() {
        Introduction intro = changedIntro("octo/cat");
        llm.on("octo/cat", r -> ScriptedLlmClient.ok(FULL_DETAIL));

        step.run(intro.getRun().getId());

        assertThat(llm.requestFor("octo/cat").userPrompt())
                .endsWith("## 자세한 분석의 \"최근에 바뀐 점\"\n- 쓸 수 있음 (입력에 새 릴리스나 CHANGELOG 최근 항목, README·CHANGELOG 변화가 있음)\n");
        Introduction saved = reload(intro);
        assertThat(saved.getDetail()).isNull();
        assertThat(saved.getDetailDoc()).startsWith("{\"version\":2,");
        DetailDoc doc = DetailDocJson.read(saved.getDetailDoc()).orElseThrow();
        assertThat(doc.sections())
                .extracting(DetailDoc.Section::title)
                .containsExactly("어떤 프로젝트인가요", "봇에게 일을 맡겨요", "무엇이 다른가요", "이런 것도 돼요", "최근에 바뀐 점", "누구에게 맞나요", "알아 둘 점");
        assertThat(doc.sections().get(0).blocks())
                .containsExactly(new DetailDoc.Paragraph("**v2** <script>x</script> `a`"));
        assertThat(doc.sections().get(1).blocks())
                .containsExactly(
                        new DetailDoc.Paragraph("설치해요"),
                        new DetailDoc.Flow(List.of(new DetailDoc.FlowStep("설치", "`pip install x`"))),
                        new DetailDoc.Code("$ x run"),
                        new DetailDoc.Paragraph("끝나면 알려 줘요"));
        assertThat(doc.sections().get(4).blocks())
                .containsExactly(new DetailDoc.Release("v2", DAY1, List.of("새 릴리스가 나왔어요")));
    }

    @Test
    void BE_043_변화가_없는_입력이면_같은_응답에서_최근에_바뀐_점을_빼고_저장한다() {
        DailyRun day1 = run(DAY1);
        pending(day1, "octo/cat", 4);
        DailyRun day2 = run(DAY2);
        Introduction intro = pending(day2, "octo/cat", 2, 4, d -> {});
        release("octo/cat", "v1.0.0", "2026-11-01T00:00:00Z"); // 직전 상세 수집 전 릴리스: 새 릴리스 아님
        llm.on("octo/cat", r -> ScriptedLlmClient.ok(FULL_DETAIL));

        step.run(day2.getId());

        assertThat(llm.requestFor("octo/cat").userPrompt()).endsWith("""
                        ## 자세한 분석의 "최근에 바뀐 점"
                        - 쓰지 않음: 입력에 새 릴리스와 CHANGELOG 최근 항목, README·CHANGELOG 변화가 없으므로 detail.recentChanges는 빈 배열
                        """);
        DetailDoc doc = DetailDocJson.read(reload(intro).getDetailDoc()).orElseThrow();
        assertThat(doc.sections())
                .extracting(DetailDoc.Section::title)
                .containsExactly("어떤 프로젝트인가요", "봇에게 일을 맡겨요", "무엇이 다른가요", "이런 것도 돼요", "누구에게 맞나요", "알아 둘 점");
        assertThat(reload(intro).getDetailDoc()).doesNotContain("release", "새 릴리스가 나왔어요");
    }

    @Test
    void BE_043_detail_형식이_틀리면_짧은_소개이고_처음_걸린_칸_경로가_실패_이유이며_토큰_비용_본문은_남는다() {
        DailyRun run = run(DAY1);
        Introduction text = pending(run, "fail/text", 1);
        Introduction emptyOverview = pending(run, "fail/overview", 2);
        Introduction unknownType = pending(run, "fail/type", 3);
        Introduction missingField = pending(run, "fail/field", 4);
        String textBody = """
                {"hook":"제목","oneLiner":"한 줄","easyExplanation":"쉽게","reason":null,"detail":"줄글"}""";
        String emptyOverviewBody = """
                {"hook":"제목","oneLiner":"한 줄","easyExplanation":"쉽게","reason":null,"detail":{"overview":[],"sections":[],"extras":[],"recentChanges":[],"who":[],"notes":[]}}""";
        llm.on("fail/text", r -> ScriptedLlmClient.ok(textBody));
        llm.on("fail/overview", r -> ScriptedLlmClient.ok(emptyOverviewBody));
        llm.on("fail/type", r -> ScriptedLlmClient.ok(FULL_DETAIL.replace("\"type\":\"code\"", "\"type\":\"table\"")));
        llm.on("fail/field", r -> ScriptedLlmClient.ok(FULL_DETAIL.replace("\"text\":\"$ x run\"", "\"lines\":[]")));

        step.run(run.getId());

        assertThat(reload(text).getAiFailureReason()).isEqualTo("응답을 읽을 수 없음: detail 형식이 아님 (detail)");
        assertThat(reload(emptyOverview).getAiFailureReason())
                .isEqualTo("응답을 읽을 수 없음: detail 형식이 아님 (detail.overview)");
        assertThat(reload(unknownType).getAiFailureReason())
                .isEqualTo("응답을 읽을 수 없음: detail 형식이 아님 (detail.sections[0].blocks[2].type)");
        assertThat(reload(missingField).getAiFailureReason())
                .isEqualTo("응답을 읽을 수 없음: detail 형식이 아님 (detail.sections[0].blocks[2].text)");
        assertThat(List.of(reload(text), reload(emptyOverview), reload(unknownType), reload(missingField)))
                .allSatisfy(saved -> {
                    assertThat(saved.getVolume()).isEqualTo(IntroVolume.SHORT);
                    assertThat(saved.getShortReason()).isEqualTo(ShortReason.AI_FAILED);
                    assertThat(saved.getAnalysisStatus()).isEqualTo(AnalysisStatus.FAILED);
                    assertThat(saved.getInputTokens()).isEqualTo(1_000);
                    assertThat(saved.getOutputTokens()).isEqualTo(500);
                    assertThat(saved.getCostUsd()).isNotNull();
                    assertThat(saved.getDetailDoc()).isNull();
                });
        assertThat(reload(text).getAiRawOutput()).isEqualTo(textBody);
        assertThat(reload(emptyOverview).getAiRawOutput()).isEqualTo(emptyOverviewBody);
    }

    // ── 실패 (F-024) ───────────────────────────────────────

    @Test
    void 오류_JSON_아님_max_tokens는_다시_요청하지_않고_refusal은_다시_요청_모델로_1번_더_부른_뒤_짧은_소개로_저장된다() {
        DailyRun run = run(DAY1);
        Introduction error = pending(run, "fail/error", 1);
        Introduction notJson = pending(run, "fail/text", 2);
        Introduction refusal = pending(run, "fail/refusal", 3);
        Introduction maxTokens = pending(run, "fail/max", 4);
        Introduction emptyObject = pending(run, "fail/empty", 5);
        Introduction ok = pending(run, "good/repo", 6);
        llm.on("fail/error", r -> {
            throw new LlmClientException("500");
        });
        llm.on("fail/text", r -> ScriptedLlmClient.ok("죄송하지만 JSON이 아니에요"));
        llm.on("fail/refusal", r -> new LlmResponse("", LlmResponse.StopReason.REFUSAL, 100, 0));
        llm.on("fail/max", r -> new LlmResponse("{\"hook\":\"잘", LlmResponse.StopReason.MAX_TOKENS, 100, 16_000));
        llm.on("fail/empty", r -> ScriptedLlmClient.ok("{}"));

        step.run(run.getId());

        for (String name : List.of("fail/error", "fail/text", "fail/max", "fail/empty", "good/repo")) {
            assertThat(llm.requestsFor(name)).as(name).isEqualTo(1);
        }
        assertThat(llm.requestsFor("fail/refusal"))
                .as("BE-106: 거절만 다시 요청 모델로 1번 더")
                .isEqualTo(2);
        for (Introduction intro : List.of(error, notJson, refusal, maxTokens, emptyObject)) {
            Introduction saved = reload(intro);
            assertThat(saved.getVolume()).isEqualTo(IntroVolume.SHORT);
            assertThat(saved.getShortReason()).isEqualTo(ShortReason.AI_FAILED);
            assertThat(saved.getAnalysisStatus()).isEqualTo(AnalysisStatus.FAILED);
            assertThat(saved.getHook()).isNull();
        }
        assertThat(reload(error).getCostUsd()).isNull();
        assertThat(reload(maxTokens).getOutputTokens()).isEqualTo(16_000); // 응답이 왔으면 비용은 남긴다
        assertThat(reload(ok).getVolume()).isEqualTo(IntroVolume.FULL);

        // AI 원본 출력·실패 이유 (F-036)
        assertThat(reload(error).getAiRawOutput()).as("응답이 오지 않음").isNull();
        assertThat(reload(error).getAiFailureReason()).isEqualTo("호출 실패: 500");
        assertThat(reload(refusal).getAiRawOutput()).isEqualTo("");
        assertThat(reload(refusal).getAiFailureReason())
                .isEqualTo("claude-opus-5-5 거절(분류 없음) 뒤 claude-opus-4-8: 거절(분류 없음)");
        assertThat(reload(maxTokens).getAiRawOutput()).isEqualTo("{\"hook\":\"잘");
        assertThat(reload(maxTokens).getAiFailureReason()).isEqualTo("응답이 MAX_TOKENS로 끝남");
        assertThat(reload(notJson).getAiRawOutput()).isEqualTo("죄송하지만 JSON이 아니에요");
        assertThat(reload(notJson).getAiFailureReason()).startsWith("응답을 읽을 수 없음: JSON이 아님");
        assertThat(reload(emptyObject).getAiRawOutput()).isEqualTo("{}");
        assertThat(reload(emptyObject).getAiFailureReason())
                .isEqualTo("응답을 읽을 수 없음: 문자열 필드가 없음 (hook, oneLiner, easyExplanation)");
        assertThat(reload(ok).getAiRawOutput()).isEqualTo(ScriptedLlmClient.VALID);
        assertThat(reload(ok).getAiFailureReason()).isNull();

        // 재실행: 짧은 소개로 바뀐 레포는 다시 부르지 않는다 (02-architecture.md §2.4)
        step.run(run.getId());
        assertThat(llm.requests).hasSize(7);
    }

    // ── 기능 설명이 없는 글 (BE-133, DEC-54, 02-architecture.md §6.6 ③) ──

    @ParameterizedTest(name = "{0}")
    @MethodSource("com.gitjoop.batch.analyze.AnalysisVerdictTest#기능_설명이_없는_글")
    void BE_133_기능_설명이_없으면_다시_부르지_않고_AI_FAILED_짧은_소개이며_토큰_비용_본문이_남고_빠짐_로그는_없다(String name, String body) {
        Introduction intro = changedIntro("octo/cat");
        long runId = intro.getRun().getId();
        llm.on("octo/cat", r -> ScriptedLlmClient.ok(body));

        assertThat(lengthWarnings(() -> step.run(runId))).as("AI 글 빠짐 로그").isEmpty();

        assertThat(llm.requests).extracting(LlmRequest::model).containsExactly(LlmRequest.Model.MAIN);
        Introduction saved = reload(intro);
        assertThat(saved.getVolume()).isEqualTo(IntroVolume.SHORT);
        assertThat(saved.getShortReason()).isEqualTo(ShortReason.AI_FAILED);
        assertThat(saved.getAnalysisStatus()).isEqualTo(AnalysisStatus.FAILED);
        assertThat(saved.getAiFailureReason()).isEqualTo("기능 설명이 없음 (detail.sections)");
        assertThat(saved.getHook()).isNull();
        assertThat(saved.getDetailDoc()).isNull();
        assertThat(saved.getAiRawOutput()).isEqualTo(body);
        assertThat(saved.getInputTokens()).isEqualTo(1_000);
        assertThat(saved.getOutputTokens()).isEqualTo(500);
        assertThat(saved.getCostUsd()).isEqualByComparingTo("0.014"); // 1000 × $4/M + 500 × $20/M
        assertThat(costs.spentInDb(runId)).as("그날 누적").isEqualByComparingTo("0.014");

        step.run(runId);
        assertThat(llm.requests).as("재실행해도 다시 부르지 않음").hasSize(1);
    }

    @Test
    void BE_133_기능_설명이_없는_응답의_비용도_그날_누적에_들어가_한도를_넘기면_다음_레포를_부르지_않는다() {
        DailyRun run = run(DAY1);
        Introduction empty = pending(run, "octo/empty", 1);
        Introduction next = pending(run, "octo/next", 2);
        String body = AnalysisVerdictTest.body("[]", AnalysisVerdictTest.OTHERS);
        // 130만 토큰 × $4/M = $5.2 > $5
        llm.on("octo/empty", r -> new LlmResponse(body, LlmResponse.StopReason.END_TURN, 1_300_000, 0));

        step.run(run.getId());

        assertThat(llm.requests).hasSize(1);
        assertThat(reload(empty).getShortReason()).isEqualTo(ShortReason.AI_FAILED);
        assertThat(reload(empty).getCostUsd()).isEqualByComparingTo("5.2");
        assertThat(reload(next).getShortReason()).isEqualTo(ShortReason.COST_LIMIT);
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("com.gitjoop.batch.analyze.AnalysisVerdictTest#기능_설명이_있는_글")
    void BE_133_내용_있는_기능_소제목이_1개라도_있으면_그것만_남겨_전체_소개로_저장한다(String name, String body, List<String> features) {
        Introduction intro = changedIntro("octo/cat");
        llm.on("octo/cat", r -> ScriptedLlmClient.ok(body));

        assertThat(lengthWarnings(() -> step.run(intro.getRun().getId()))).isEmpty();

        List<String> expected = new ArrayList<>(List.of("어떤 프로젝트인가요"));
        expected.addAll(features);
        expected.addAll(List.of("이런 것도 돼요", "최근에 바뀐 점", "누구에게 맞나요", "알아 둘 점"));
        assertSavedAsFull(reload(intro), expected);
    }

    @Test
    void BE_133_기능_설명이_있으면_who나_notes가_비어도_전체_소개이고_who가_비었을_때만_경고_한_줄이다() {
        String others = AnalysisVerdictTest.OTHERS;
        String noWho = others.replace("[\"회의가 많은 팀에 맞아요\"]", "[]");
        String noNotes = others.replace("[\"아직 베타예요\"]", "[]");
        String neither = noWho.replace("[\"아직 베타예요\"]", "[]");
        DailyRun run = run(DAY1);
        Introduction who = pending(run, "octo/who", 1);
        Introduction notes = pending(run, "octo/notes", 2);
        Introduction both = pending(run, "octo/both", 3);
        String sections = "[" + AnalysisVerdictTest.FEATURE + "]";
        llm.on("octo/who", r -> ScriptedLlmClient.ok(AnalysisVerdictTest.body(sections, noWho)));
        llm.on("octo/notes", r -> ScriptedLlmClient.ok(AnalysisVerdictTest.body(sections, noNotes)));
        llm.on("octo/both", r -> ScriptedLlmClient.ok(AnalysisVerdictTest.body(sections, neither)));

        List<String> warnings = lengthWarnings(() -> step.run(run.getId()));

        assertSavedAsFull(reload(who), List.of("어떤 프로젝트인가요", "회의를 정리해요", "이런 것도 돼요", "알아 둘 점"));
        assertSavedAsFull(reload(notes), List.of("어떤 프로젝트인가요", "회의를 정리해요", "이런 것도 돼요", "누구에게 맞나요"));
        assertSavedAsFull(reload(both), List.of("어떤 프로젝트인가요", "회의를 정리해요", "이런 것도 돼요"));
        assertThat(warnings).containsExactly("AI 글 빠짐 (octo/who): detail.who", "AI 글 빠짐 (octo/both): detail.who");
    }

    static void assertSavedAsFull(Introduction saved, List<String> titles) {
        assertThat(saved.getVolume()).isEqualTo(IntroVolume.FULL);
        assertThat(saved.getAnalysisStatus()).isEqualTo(AnalysisStatus.DONE);
        assertThat(saved.getShortReason()).isNull();
        assertThat(saved.getAiFailureReason()).isNull();
        assertThat(titles(saved)).isEqualTo(titles);
    }

    @Test
    void BE_133_기능_설명이_없고_who_형식도_틀리면_지금처럼_형식_오류가_실패_이유다() {
        DailyRun run = run(DAY1);
        Introduction intro = pending(run, "octo/cat", 1);
        String body = AnalysisVerdictTest.body("[]", AnalysisVerdictTest.OTHERS).replace("\"who\":", "\"whom\":");
        llm.on("octo/cat", r -> ScriptedLlmClient.ok(body));

        step.run(run.getId());

        assertThat(reload(intro).getShortReason()).isEqualTo(ShortReason.AI_FAILED);
        assertThat(reload(intro).getAiFailureReason()).isEqualTo("응답을 읽을 수 없음: detail 형식이 아님 (detail.who)");
    }

    // ── 처리 중 오류로 남은 행의 단계 끝 정리 (gitjoop-docs#105) ──

    /** {@code brokenRepo}의 전체 소개 저장에서 예외를 던지는 저장기. 던지기 전에 {@code beforeThrow}를 부른다. */
    IntroductionResultWriter failingSaveFor(String brokenRepo, Runnable beforeThrow) {
        return new IntroductionResultWriter(em, introductions, transactionManager, clock) {
            @Override
            void saveFull(AnalysisJob job, AnalysisOutput output, AnalysisUsage usage) {
                if (job.fullName().equals(brokenRepo)) {
                    beforeThrow.run();
                    throw new IllegalStateException("저장 오류");
                }
                super.saveFull(job, output, usage);
            }
        };
    }

    LlmAnalyzeStep stepWith(IntroductionResultWriter w) {
        return new LlmAnalyzeStep(llm, inputs, w, costs, properties, clock);
    }

    @Test
    void 처리_중_오류로_대기에_남은_행은_단계_끝에_AI_실패가_되고_고정_이유를_남긴다() {
        DailyRun run = run(DAY1);
        Introduction broken = pending(run, "octo/broken", 1);
        Introduction ok = pending(run, "octo/ok", 2);

        stepWith(failingSaveFor("octo/broken", () -> {})).run(run.getId());

        Introduction saved = reload(broken);
        assertThat(saved.getVolume()).isEqualTo(IntroVolume.SHORT);
        assertThat(saved.getShortReason()).isEqualTo(ShortReason.AI_FAILED);
        assertThat(saved.getAnalysisStatus()).isEqualTo(AnalysisStatus.FAILED);
        assertThat(saved.getAiFailureReason()).isEqualTo("처리 중 오류로 결과를 저장하지 못함");
        assertThat(reload(ok).getAnalysisStatus()).isEqualTo(AnalysisStatus.DONE);
        assertThat(reload(ok).getAiFailureReason()).isNull();
    }

    @Test
    void 처리_중_오류로_남은_행도_마감이_지났으면_단계_끝에_마감이_되고_이유는_비운다() {
        DailyRun run = run(DAY1);
        Introduction broken = pending(run, "octo/broken", 1);
        Introduction next = pending(run, "octo/next", 2);

        // 저장 오류가 나는 사이 07:50이 지난다 → 다음 행은 호출 전에 마감, 남은 broken은 단계 끝 정리
        stepWith(failingSaveFor("octo/broken", () -> clock.set(DAY1, LocalTime.of(7, 50))))
                .run(run.getId());

        assertThat(llm.requests).hasSize(1);
        for (Introduction intro : List.of(broken, next)) {
            Introduction saved = reload(intro);
            assertThat(saved.getShortReason()).isEqualTo(ShortReason.DEADLINE_PASSED);
            assertThat(saved.getAnalysisStatus()).isEqualTo(AnalysisStatus.DEADLINE_PASSED);
            assertThat(saved.getAiFailureReason()).as("마감은 AI 실패가 아님").isNull();
        }
    }

    // ── 비용 한도 (F-032) ──────────────────────────────────

    @Test
    void 누적_비용이_한도를_넘은_뒤의_레포는_호출되지_않고_운영자_알림은_그날_1번만() {
        DailyRun run = run(DAY1);
        List<Introduction> intros = new ArrayList<>();
        for (int rank = 1; rank <= 6; rank++) {
            intros.add(pending(run, "octo/r" + rank, rank));
        }
        // 호출 1번에 입력 50만 토큰 × $4/M = $2. 3번 뒤 누적 $6 > $5
        llm.defaultBehavior = r -> costing(500_000);

        step.run(run.getId());

        assertThat(llm.requests).hasSize(3);
        List<Introduction> saved = intros.stream().map(this::reload).toList();
        assertThat(saved)
                .filteredOn(i -> i.getAnalysisStatus() == AnalysisStatus.DONE)
                .hasSize(3);
        assertThat(saved)
                .filteredOn(i -> i.getAnalysisStatus() == AnalysisStatus.COST_LIMIT)
                .hasSize(3)
                .allSatisfy(i -> {
                    assertThat(i.getVolume()).isEqualTo(IntroVolume.SHORT);
                    assertThat(i.getShortReason()).isEqualTo(ShortReason.COST_LIMIT);
                    assertThat(i.getAiFailureReason()).as("비용 한도는 AI 실패가 아님").isNull();
                    assertThat(i.getAiRawOutput()).isNull();
                });
        assertThat(alerts.sent).hasSize(1);
        assertThat(alerts.sent.getFirst().type()).isEqualTo(AlertType.AI_COST_LIMIT);
        assertThat(alerts.sent.getFirst().message()).endsWith("를 넘었어요. 남은 저장소는 AI를 부르지 않고 짧은 소개로 넣어요.");
        assertThat(alerts.sent.getFirst().date()).isEqualTo(DAY1);
        assertThat(runs.findById(run.getId()).orElseThrow().getAiCostLimitAlertedAt())
                .isNotNull();

        // 같은 날 다시 불려 대기 행이 또 있어도(재시작 등) 호출하지 않고, 알림도 다시 보내지 않는다
        Introduction late = pending(run, "octo/late", 7);
        step.run(run.getId());
        assertThat(llm.requests).hasSize(3);
        assertThat(reload(late).getShortReason()).isEqualTo(ShortReason.COST_LIMIT);
        assertThat(alerts.sent).hasSize(1);
    }

    @Test
    void BE_069_그날_레포_설명_호출_비용을_더한_값으로_한도를_보므로_그만큼_일찍_멈춘다() {
        DailyRun run = run(DAY1);
        List<Introduction> intros = new ArrayList<>();
        for (int rank = 1; rank <= 6; rank++) {
            intros.add(pending(run, "octo/r" + rank, rank));
        }
        long repoId = intros.getFirst().getRepo().getId();
        describeCall(repoId, DAY1, "2"); // 그날 레포 설명 $2
        describeCall(repoId, DAY1.minusDays(1), "100"); // 다른 날은 세지 않음
        llm.defaultBehavior = r -> costing(500_000); // $2

        step.run(run.getId());

        assertThat(llm.requests)
                .as("$2 + $2 × 2 = $6 > $5 이므로 레포 설명 비용이 없을 때(3번)보다 1번 적다")
                .hasSize(2);
        assertThat(intros.stream().map(this::reload))
                .filteredOn(i -> i.getAnalysisStatus() == AnalysisStatus.COST_LIMIT)
                .hasSize(4);
        assertThat(alerts.sent).hasSize(1);
        assertThat(costs.spentInDb(run.getId())).isEqualByComparingTo("6");
    }

    void describeCall(long repoId, LocalDate date, String cost) {
        jdbc.update(
                "insert into repo_description_call (repo_id, kind, call_date, status, cost_usd, created_at)"
                        + " values (?, 'NEW', ?, 'OK', ?::numeric, now())",
                repoId,
                date,
                cost);
    }

    @Test
    void 마지막_레포_호출로_한도를_넘어_남은_레포가_없어도_알림은_1번() {
        DailyRun run = run(DAY1);
        Introduction a = pending(run, "octo/a", 1);
        Introduction b = pending(run, "octo/b", 2);
        llm.on("octo/a", r -> costing(500_000)); // $2
        llm.on("octo/b", r -> costing(1_000_000)); // $4 → 누적 $6, 뒤에 레포 없음

        step.run(run.getId());

        assertThat(llm.requests).hasSize(2);
        assertThat(List.of(reload(a), reload(b)))
                .allSatisfy(i -> assertThat(i.getAnalysisStatus()).isEqualTo(AnalysisStatus.DONE));
        assertThat(alerts.sent).hasSize(1);
        assertThat(alerts.sent.getFirst().type()).isEqualTo(AlertType.AI_COST_LIMIT);
        assertThat(alerts.sent.getFirst().date()).isEqualTo(DAY1);
        assertThat(runs.findById(run.getId()).orElseThrow().getAiCostLimitAlertedAt())
                .isNotNull();

        // 같은 날 다시 불려도(대기 행 없음) 다시 보내지 않는다
        step.run(run.getId());
        assertThat(alerts.sent).hasSize(1);
    }

    @Test
    void 알림_보내기가_실패해도_다시_보내지_않는다() {
        DailyRun run = run(DAY1);
        pending(run, "octo/a", 1);
        llm.on("octo/a", r -> costing(1_500_000)); // $6
        alerts.failNext = true;

        step.run(run.getId());
        step.run(run.getId());

        assertThat(alerts.attempts).isEqualTo(1);
        assertThat(runs.findById(run.getId()).orElseThrow().getAiCostLimitAlertedAt())
                .isNotNull();
    }

    @Test
    void 한도와_같은_누적_비용은_넘은_것이_아니다() {
        DailyRun run = run(DAY1);
        Introduction first = pending(run, "octo/a", 1);
        Introduction second = pending(run, "octo/b", 2);
        llm.on("octo/a", r -> costing(1_250_000)); // 정확히 $5
        llm.on("octo/b", r -> costing(0)); // 누적은 $5 그대로 (단계 끝 확인도 넘지 않음)

        step.run(run.getId());

        assertThat(reload(first).getCostUsd()).isEqualByComparingTo(BigDecimal.valueOf(5));
        assertThat(reload(second).getAnalysisStatus()).isEqualTo(AnalysisStatus.DONE);
        assertThat(alerts.sent).isEmpty();
    }

    // ── 07:50 마감 (F-025) ─────────────────────────────────

    @Test
    void 실행_중_07시50분을_넘기면_끝나지_않은_레포가_짧은_소개가_되고_새_호출이_없다() {
        DailyRun run = run(DAY1);
        Introduction r1 = pending(run, "octo/r1", 1);
        Introduction r2 = pending(run, "octo/r2", 2);
        Introduction r3 = pending(run, "octo/r3", 3);
        Introduction r4 = pending(run, "octo/r4", 4);
        // r2의 응답이 오기 직전에 07:50이 지난다
        llm.on("octo/r2", r -> {
            clock.set(DAY1, LocalTime.of(7, 50));
            return ScriptedLlmClient.ok(ScriptedLlmClient.VALID);
        });

        step.run(run.getId());

        assertThat(llm.requests).hasSize(2);
        assertThat(reload(r1).getAnalysisStatus()).isEqualTo(AnalysisStatus.DONE);
        for (Introduction intro : List.of(r2, r3, r4)) {
            Introduction saved = reload(intro);
            assertThat(saved.getVolume()).isEqualTo(IntroVolume.SHORT);
            assertThat(saved.getShortReason()).isEqualTo(ShortReason.DEADLINE_PASSED);
            assertThat(saved.getAnalysisStatus()).isEqualTo(AnalysisStatus.DEADLINE_PASSED);
            assertThat(saved.getHook()).isNull();
            assertThat(saved.getAiFailureReason()).as("마감은 AI 실패가 아님").isNull();
        }
        // 마감 뒤 도착한 r2의 응답은 비용과 함께 본문도 남긴다 (F-036)
        assertThat(reload(r2).getCostUsd()).isNotNull();
        assertThat(reload(r2).getAiRawOutput()).isEqualTo(ScriptedLlmClient.VALID);
        assertThat(reload(r3).getAiRawOutput()).isNull();
    }

    @Test
    @Timeout(20)
    void 응답을_기다리는_중에_07시50분이_지나면_그_호출을_취소한다() {
        DailyRun run = run(DAY1);
        Introduction slow = pending(run, "octo/slow", 1);
        Introduction next = pending(run, "octo/next", 2);
        llm.on("octo/slow", r -> {
            clock.set(DAY1, LocalTime.of(7, 51));
            ScriptedLlmClient.sleep(Duration.ofSeconds(60)); // 마감 감시가 인터럽트로 깨운다
            return ScriptedLlmClient.ok(ScriptedLlmClient.VALID);
        });

        step.run(run.getId());

        assertThat(llm.requests).hasSize(1);
        assertThat(reload(slow).getShortReason()).isEqualTo(ShortReason.DEADLINE_PASSED);
        assertThat(reload(next).getShortReason()).isEqualTo(ShortReason.DEADLINE_PASSED);
        assertThat(reload(next).getAiFailureReason()).as("마감 정리는 AI 실패가 아님").isNull();
    }

    @Test
    void 마감_07시50분_이후에_처음_불리면_호출_없이_대기_행이_모두_짧은_소개가_된다() {
        DailyRun run = run(DAY1);
        Introduction a = pending(run, "octo/a", 1);
        Introduction b = pending(run, "octo/b", 2);
        Introduction failedDetail = pending(run, "octo/c", 3);
        failedDetail.downgradeToShort(ShortReason.DETAIL_FAILED, AnalysisStatus.NOT_REQUIRED, clock.instant());
        introductions.save(failedDetail);
        clock.set(DAY1, LocalTime.of(7, 55));

        step.run(run.getId());

        assertThat(llm.requests).isEmpty();
        assertThat(List.of(reload(a), reload(b))).allSatisfy(i -> {
            assertThat(i.getVolume()).isEqualTo(IntroVolume.SHORT);
            assertThat(i.getShortReason()).isEqualTo(ShortReason.DEADLINE_PASSED);
            assertThat(i.getAiFailureReason()).isNull();
        });
        assertThat(reload(failedDetail).getAiFailureReason())
                .as("상세 수집 실패도 AI 실패가 아님")
                .isNull();
        assertThat(reload(failedDetail).getShortReason()).isEqualTo(ShortReason.DETAIL_FAILED); // 건드리지 않음
    }

    @Test
    void 마감_끄기_설정이면_07시50분_이후에도_호출되어_전체_소개가_된다() {
        DailyRun run = run(DAY1);
        Introduction a = pending(run, "octo/a", 1);
        Introduction b = pending(run, "octo/b", 2);
        clock.set(DAY1, LocalTime.of(9, 0));

        step(DEFAULT_CONCURRENCY, false).run(run.getId());

        assertThat(llm.requests).hasSize(2);
        assertThat(List.of(reload(a), reload(b))).allSatisfy(i -> {
            assertThat(i.getVolume()).isEqualTo(IntroVolume.FULL);
            assertThat(i.getAnalysisStatus()).isEqualTo(AnalysisStatus.DONE);
            assertThat(i.getShortReason()).isNull();
        });
    }

    @Test
    void 마감_인자가_false면_마감_설정이_켜져_있고_07시50분_이후여도_전체_소개가_된다() {
        // BE-040: 관리 실행(runDay)은 07:50 마감을 보지 않는다 (01-backend-setup.md §5.1, F-037)
        DailyRun run = run(DAY1);
        Introduction a = pending(run, "octo/a", 1);
        Introduction b = pending(run, "octo/b", 2);
        clock.set(DAY1, LocalTime.of(7, 55));

        step(DEFAULT_CONCURRENCY, true).run(run.getId(), false);

        assertThat(llm.requests).hasSize(2);
        assertThat(List.of(reload(a), reload(b))).allSatisfy(i -> {
            assertThat(i.getVolume()).isEqualTo(IntroVolume.FULL);
            assertThat(i.getAnalysisStatus()).isEqualTo(AnalysisStatus.DONE);
            assertThat(i.getShortReason()).isNull();
        });
        assertThat(jdbc.queryForObject(
                        "select count(*) from introduction where analysis_status = 'DEADLINE_PASSED'", Integer.class))
                .isZero();
    }

    @Test
    void 마감_인자가_true면_지금처럼_07시50분_이후에_짧은_소개가_되고_마감_설정이_꺼져_있으면_보지_않는다() {
        DailyRun run = run(DAY1);
        Introduction a = pending(run, "octo/a", 1);
        clock.set(DAY1, LocalTime.of(7, 55));

        step(DEFAULT_CONCURRENCY, true).run(run.getId(), true);

        assertThat(llm.requests).isEmpty();
        assertThat(reload(a).getShortReason()).isEqualTo(ShortReason.DEADLINE_PASSED);

        DailyRun day2 = run(DAY2);
        Introduction b = pending(day2, "octo/b", 1);
        clock.set(DAY2, LocalTime.of(7, 55));

        step(DEFAULT_CONCURRENCY, false).run(day2.getId(), true);

        assertThat(reload(b).getVolume()).isEqualTo(IntroVolume.FULL);
        assertThat(reload(b).getAnalysisStatus()).isEqualTo(AnalysisStatus.DONE);
    }

    @Test
    void 마감_끄기_설정이면_실행_중_07시50분을_넘겨도_취소하지_않는다() {
        DailyRun run = run(DAY1);
        Introduction r1 = pending(run, "octo/r1", 1);
        Introduction r2 = pending(run, "octo/r2", 2);
        Introduction r3 = pending(run, "octo/r3", 3);
        llm.on("octo/r1", r -> {
            clock.set(DAY1, LocalTime.of(7, 51));
            ScriptedLlmClient.sleep(Duration.ofMillis(200)); // 감시가 돌았다면 이 사이에 취소됐을 것
            return ScriptedLlmClient.ok(ScriptedLlmClient.VALID);
        });

        step(1, false).run(run.getId());

        assertThat(llm.requests).hasSize(3);
        assertThat(List.of(reload(r1), reload(r2), reload(r3)))
                .allSatisfy(i -> assertThat(i.getAnalysisStatus()).isEqualTo(AnalysisStatus.DONE));
    }

    // ── local 가짜 (05-tickets.md) ───────────────────

    @Test
    void local_가짜_응답으로_분석한_레포는_전체_소개로_저장된다() {
        DailyRun run = run(DAY1);
        Introduction intro = pending(run, "octo/cat", 1);
        release("octo/cat", "v1.0.0", "2026-11-15T00:00:00Z");
        LocalLlmClient local = new LocalLlmClient();
        llm.defaultBehavior = local::complete;

        step.run(run.getId());

        Introduction saved = reload(intro);
        assertThat(saved.getVolume()).isEqualTo(IntroVolume.FULL);
        assertThat(saved.getAnalysisStatus()).isEqualTo(AnalysisStatus.DONE);
        assertThat(saved.getHook()).isNotBlank().hasSizeLessThanOrEqualTo(40);
        assertThat(saved.getLabel()).isNotBlank().hasSizeLessThanOrEqualTo(25);
        assertThat(saved.getEasyExplanation().split("\n\n")).as("두 문단").hasSize(2);
        assertThat(saved.getReason()).isNotBlank();
        assertThat(saved.getEvidenceIds()).isEqualTo("[]");
        assertThat(saved.getInputTokens()).isZero();
        assertThat(saved.getOutputTokens()).isZero();
        assertThat(saved.getCostUsd()).isEqualByComparingTo(BigDecimal.ZERO);
        assertThat(DetailDocJson.read(saved.getDetailDoc()))
                .hasValueSatisfying(doc -> assertThat(doc.sections())
                        .extracting(DetailDoc.Section::title)
                        .containsExactly(
                                "어떤 프로젝트인가요",
                                "어떻게 동작하나요",
                                "실제 AI와 무엇이 다른가요",
                                "이런 것도 돼요",
                                "최근에 바뀐 점",
                                "누구에게 맞나요",
                                "알아 둘 점"));
    }

    // ── 동시 호출 ───────────────────────────────────────────

    @Test
    @Timeout(30)
    void 기본_동시_호출_수_4로_동시에_부르고_모두_전체_소개로_저장된다() {
        DailyRun run = run(DAY1);
        List<Introduction> intros = new ArrayList<>();
        for (int rank = 1; rank <= 8; rank++) {
            intros.add(pending(run, "octo/r" + rank, rank));
        }
        // 처음 4개 호출은 4개가 동시에 들어와야 통과하는 장벽에서 만난다 (동시 호출이 4보다 적으면 시간 초과 → 실패)
        CyclicBarrier together = new CyclicBarrier(DEFAULT_CONCURRENCY);
        AtomicInteger calls = new AtomicInteger();
        AtomicInteger inFlight = new AtomicInteger();
        AtomicInteger maxInFlight = new AtomicInteger();
        llm.defaultBehavior = r -> {
            maxInFlight.accumulateAndGet(inFlight.incrementAndGet(), Math::max);
            try {
                if (calls.incrementAndGet() <= DEFAULT_CONCURRENCY) {
                    together.await(10, TimeUnit.SECONDS);
                }
                return ScriptedLlmClient.ok(ScriptedLlmClient.VALID);
            } catch (Exception e) {
                throw new LlmClientException("동시에 4개가 들어오지 않음", e);
            } finally {
                inFlight.decrementAndGet();
            }
        };

        step(DEFAULT_CONCURRENCY).run(run.getId());

        assertThat(llm.requests).hasSize(8);
        assertThat(maxInFlight.get()).isEqualTo(DEFAULT_CONCURRENCY);
        assertThat(intros.stream().map(this::reload).toList()).allSatisfy(i -> {
            assertThat(i.getAnalysisStatus()).isEqualTo(AnalysisStatus.DONE);
            assertThat(i.getVolume()).isEqualTo(IntroVolume.FULL);
        });
    }

    // ── 중단 (앱 종료 등, 02-architecture.md §2.3 재시작) ───

    @Test
    @Timeout(30)
    void 단계를_부른_스레드가_인터럽트되면_남은_행은_대기로_두고_재실행_때_이어서_한다() throws Exception {
        DailyRun run = run(DAY1);
        List<Introduction> intros = new ArrayList<>();
        for (int rank = 1; rank <= 6; rank++) {
            intros.add(pending(run, "octo/r" + rank, rank));
        }
        // r1: 인터럽트와 거의 같이 응답이 도착 → 평소처럼 저장(비용도 남김). 나머지: 인터럽트로 취소되는 긴 호출
        llm.on("octo/r1", r -> {
            ScriptedLlmClient.sleep(Duration.ofSeconds(60), true);
            return costing(1_000);
        });
        llm.defaultBehavior = r -> {
            ScriptedLlmClient.sleep(Duration.ofSeconds(60));
            return ScriptedLlmClient.ok(ScriptedLlmClient.VALID);
        };
        AtomicReference<Throwable> thrown = new AtomicReference<>();
        AtomicReference<Boolean> interruptFlag = new AtomicReference<>();
        Thread caller = Thread.ofPlatform().start(() -> {
            try {
                step(4).run(run.getId());
            } catch (Throwable t) {
                thrown.set(t);
            }
            interruptFlag.set(Thread.currentThread().isInterrupted());
        });
        assertThat(llm.awaitRequests(4, Duration.ofSeconds(10)))
                .as("동시 호출 4개가 시작됨")
                .isTrue();

        caller.interrupt(); // 예: 앱 종료 때 스케줄러 스레드풀의 shutdownNow
        caller.join(TimeUnit.SECONDS.toMillis(20));

        assertThat(caller.isAlive()).isFalse();
        assertThat(thrown.get()).isInstanceOf(CancellationException.class);
        assertThat(interruptFlag.get()).isTrue();
        assertThat(llm.joinCallers(Duration.ofSeconds(10)))
                .as("LLM을 부른 작업자가 모두 끝남")
                .isTrue();
        assertThat(llm.requests).hasSize(4);
        Introduction r1 = reload(intros.getFirst());
        assertThat(r1.getAnalysisStatus()).isEqualTo(AnalysisStatus.DONE);
        assertThat(r1.getCostUsd()).isEqualByComparingTo("0.004");
        assertThat(intros.subList(1, 6).stream().map(this::reload).toList()).allSatisfy(i -> {
            assertThat(i.getAnalysisStatus()).isEqualTo(AnalysisStatus.PENDING);
            assertThat(i.getVolume()).isEqualTo(IntroVolume.FULL);
            assertThat(i.getShortReason()).isNull();
        });

        // 재시작: 같은 단계를 다시 부르면 남은 5개만 부른다
        llm.reset();
        step.run(run.getId());
        assertThat(llm.requests).hasSize(5);
        assertThat(intros.stream().map(this::reload).toList())
                .allSatisfy(i -> assertThat(i.getAnalysisStatus()).isEqualTo(AnalysisStatus.DONE));
    }

    // ── 잠금 밖 저장 (BE-084) ───────────────────────────────

    @Test
    @Timeout(30)
    void 한_작업자의_응답_저장이_멈춰_있는_동안_다른_작업자가_AI_호출을_시작한다() throws Exception {
        DailyRun run = run(DAY1);
        List<Introduction> intros =
                List.of(pending(run, "octo/r1", 1), pending(run, "octo/r2", 2), pending(run, "octo/r3", 3));
        // r1 저장은 r3 호출이 들어올 때까지 멈춘다. r2 호출은 r1 저장이 시작된 뒤에 끝나므로, r3는 r1 저장 중에 불려야 한다.
        CountDownLatch r1Saving = new CountDownLatch(1);
        AtomicReference<Boolean> r3CalledWhileSaving = new AtomicReference<>();
        IntroductionResultWriter slowR1 = new IntroductionResultWriter(em, introductions, transactionManager, clock) {
            @Override
            void saveFull(AnalysisJob job, AnalysisOutput output, AnalysisUsage usage) {
                if (job.fullName().equals("octo/r1")) {
                    r1Saving.countDown();
                    try {
                        r3CalledWhileSaving.set(llm.awaitRequests(3, Duration.ofSeconds(5)));
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                        r3CalledWhileSaving.set(false);
                    }
                }
                super.saveFull(job, output, usage);
            }
        };
        llm.on("octo/r2", r -> {
            try {
                assertThat(r1Saving.await(10, TimeUnit.SECONDS)).isTrue();
            } catch (InterruptedException e) {
                throw new LlmClientException("기다리는 중 인터럽트", e);
            }
            return ScriptedLlmClient.ok(ScriptedLlmClient.VALID);
        });

        new LlmAnalyzeStep(
                        llm,
                        inputs,
                        slowR1,
                        costs,
                        analyzeSettings(2, true, properties.analyze().cancelGrace()),
                        clock)
                .run(run.getId());

        assertThat(r3CalledWhileSaving.get()).as("r1 저장이 멈춘 동안 r3 호출이 시작됨").isTrue();
        assertThat(llm.requests).hasSize(3);
        assertThat(intros.stream().map(this::reload).toList())
                .allSatisfy(i -> assertThat(i.getAnalysisStatus()).isEqualTo(AnalysisStatus.DONE));
    }

    // ── 저장 중의 취소 (BE-042) ─────────────────────────────

    /** 저장 중에 멈추는 시간. 마감 감시 간격({@value LlmAnalyzeStep#POLL_MILLIS}ms)보다 충분히 길다. */
    static final Duration SAVE_PAUSE = Duration.ofMillis(300);

    /**
     * {@code slowRepo}의 응답 저장(토큰·비용이 있는 저장)이 불리면 {@link #SAVE_PAUSE}만큼 멈춘 뒤(인터럽트가 와도 끝까지 멈추고
     * 표시는 되살림) 그 스레드의 인터럽트 표시를 기록하고 진짜 저장을 부른다. 저장 도중 취소를 반복 실행에 기대지 않고 재현한다.
     */
    class SlowSaveWriter extends IntroductionResultWriter {
        final String slowRepo;
        final boolean evenWithoutUsage;
        final CountDownLatch saving = new CountDownLatch(1);
        final AtomicReference<Boolean> interruptedAfterPause = new AtomicReference<>();

        SlowSaveWriter(String slowRepo) {
            this(slowRepo, false);
        }

        /** {@code evenWithoutUsage}면 호출 없이 하는 저장(마감·비용 한도 짧은 소개)에서도 멈춘다. */
        SlowSaveWriter(String slowRepo, boolean evenWithoutUsage) {
            super(em, introductions, transactionManager, clock);
            this.slowRepo = slowRepo;
            this.evenWithoutUsage = evenWithoutUsage;
        }

        @Override
        void saveFull(AnalysisJob job, AnalysisOutput output, AnalysisUsage usage) {
            pauseIfSlow(job, usage);
            super.saveFull(job, output, usage);
        }

        @Override
        void toShort(AnalysisJob job, AnalysisStatus status, ShortReason reason, AnalysisUsage usage) {
            pauseIfSlow(job, usage);
            super.toShort(job, status, reason, usage);
        }

        @Override
        void toAiFailed(AnalysisJob job, String failureReason, AnalysisUsage usage) {
            pauseIfSlow(job, usage);
            super.toAiFailed(job, failureReason, usage);
        }

        private void pauseIfSlow(AnalysisJob job, AnalysisUsage usage) {
            if ((usage == null && !evenWithoutUsage) || !job.fullName().equals(slowRepo)) {
                return;
            }
            saving.countDown();
            long until = System.nanoTime() + SAVE_PAUSE.toNanos();
            boolean interrupted = false;
            long left;
            while ((left = until - System.nanoTime()) > 0) {
                try {
                    TimeUnit.NANOSECONDS.sleep(left);
                } catch (InterruptedException e) {
                    interrupted = true;
                }
            }
            if (interrupted) {
                Thread.currentThread().interrupt();
            }
            interruptedAfterPause.set(Thread.currentThread().isInterrupted());
        }
    }

    @Test
    @Timeout(30)
    void 늦은_응답을_저장하는_중에_07시50분_마감_취소가_일어나도_저장_스레드는_인터럽트되지_않고_비용과_본문이_남는다() {
        DailyRun run = run(DAY1);
        Introduction r1 = pending(run, "octo/r1", 1);
        Introduction r2 = pending(run, "octo/r2", 2);
        Introduction r3 = pending(run, "octo/r3", 3);
        // r1의 응답이 오기 직전에 07:50이 지난다 → 마감 뒤 응답 저장 중(300ms)에 마감 감시가 취소한다
        llm.on("octo/r1", r -> {
            clock.set(DAY1, LocalTime.of(7, 50));
            return costing(10_000);
        });
        SlowSaveWriter slow = new SlowSaveWriter("octo/r1");

        stepWith(slow).run(run.getId());

        assertThat(slow.saving.getCount()).as("늦은 응답 저장이 불림").isZero();
        assertThat(slow.interruptedAfterPause.get()).as("저장 중인 스레드는 인터럽트하지 않음").isFalse();
        Introduction saved = reload(r1);
        assertThat(saved.getAnalysisStatus()).isEqualTo(AnalysisStatus.DEADLINE_PASSED);
        assertThat(saved.getShortReason()).isEqualTo(ShortReason.DEADLINE_PASSED);
        assertThat(saved.getCostUsd()).isNotNull().isEqualByComparingTo("0.04"); // 10000 × $4/M
        assertThat(saved.getAiRawOutput()).isEqualTo(ScriptedLlmClient.VALID);
        for (Introduction rest : List.of(r2, r3)) {
            assertThat(reload(rest).getAnalysisStatus()).isEqualTo(AnalysisStatus.DEADLINE_PASSED);
            assertThat(reload(rest).getCostUsd()).isNull();
        }
        assertThat(llm.requests).as("새 호출 없음").hasSize(1);
    }

    // ── 사용량 계산 예외 뒤의 호출 끝 표시 (gitjoop-docs#260) ──

    @Test
    @Timeout(30)
    void 사용량_계산이_예외를_던진_작업자는_호출_중이_아니게_되어_다음_행_저장_중의_마감_취소에_인터럽트되지_않는다() {
        DailyRun run = run(DAY1);
        Introduction r1 = pending(run, "octo/r1", 1);
        Introduction r2 = pending(run, "octo/r2", 2);
        // r1 응답 직전에 07:50이 지나고, 빈 응답이라 사용량 계산이 예외를 던진다 → 같은 작업자가 r2를 호출 없이 마감 저장(300ms)
        llm.on("octo/r1", r -> {
            clock.set(DAY1, LocalTime.of(7, 50));
            return null;
        });
        SlowSaveWriter slow = new SlowSaveWriter("octo/r2", true);

        stepWith(slow).run(run.getId());

        assertThat(slow.saving.getCount()).as("r2 마감 저장이 불림").isZero();
        assertThat(slow.interruptedAfterPause.get())
                .as("저장 중인 작업자는 마감 취소에 인터럽트되지 않음")
                .isFalse();
        assertThat(llm.requests).hasSize(1);
        for (Introduction intro : List.of(r1, r2)) {
            Introduction saved = reload(intro);
            assertThat(saved.getAnalysisStatus()).isEqualTo(AnalysisStatus.DEADLINE_PASSED);
            assertThat(saved.getCostUsd()).isNull();
        }
    }

    @Test
    void 사용량_계산이_예외를_던진_행은_단계_끝에_AI_실패_짧은_소개가_되고_비용을_남기지_않는다() {
        DailyRun run = run(DAY1);
        Introduction broken = pending(run, "octo/broken", 1);
        Introduction ok = pending(run, "octo/ok", 2);
        llm.on("octo/broken", r -> null);

        stepWith(writer).run(run.getId());

        assertThat(llm.requests).hasSize(2);
        Introduction saved = reload(broken);
        assertThat(saved.getAnalysisStatus()).isEqualTo(AnalysisStatus.FAILED);
        assertThat(saved.getVolume()).isEqualTo(IntroVolume.SHORT);
        assertThat(saved.getShortReason()).isEqualTo(ShortReason.AI_FAILED);
        assertThat(saved.getAiFailureReason()).isEqualTo("처리 중 오류로 결과를 저장하지 못함");
        assertThat(saved.getCostUsd()).isNull();
        assertThat(reload(ok).getAnalysisStatus()).isEqualTo(AnalysisStatus.DONE);
    }

    @Test
    @Timeout(30)
    void 응답을_저장하는_중에_부른_스레드를_인터럽트하면_그_행은_응답대로_저장되고_남은_행은_대기로_둔다() throws Exception {
        DailyRun run = run(DAY1);
        Introduction r1 = pending(run, "octo/r1", 1);
        Introduction r2 = pending(run, "octo/r2", 2);
        Introduction r3 = pending(run, "octo/r3", 3);
        llm.on("octo/r1", r -> costing(1_000));
        SlowSaveWriter slow = new SlowSaveWriter("octo/r1");
        AtomicReference<Throwable> thrown = new AtomicReference<>();
        AtomicReference<Boolean> interruptFlag = new AtomicReference<>();
        Thread caller = Thread.ofPlatform().start(() -> {
            try {
                stepWith(slow).run(run.getId());
            } catch (Throwable t) {
                thrown.set(t);
            }
            interruptFlag.set(Thread.currentThread().isInterrupted());
        });
        assertThat(slow.saving.await(10, TimeUnit.SECONDS)).as("r1 응답 저장이 시작됨").isTrue();

        caller.interrupt(); // 저장이 300ms 멈춰 있는 동안
        caller.join(TimeUnit.SECONDS.toMillis(20));

        assertThat(caller.isAlive()).isFalse();
        assertThat(thrown.get()).isInstanceOf(CancellationException.class);
        assertThat(interruptFlag.get()).as("부른 스레드의 인터럽트 표시는 되살림").isTrue();
        assertThat(slow.interruptedAfterPause.get()).as("저장 중인 스레드는 인터럽트하지 않음").isFalse();
        Introduction saved = reload(r1);
        assertThat(saved.getAnalysisStatus()).isEqualTo(AnalysisStatus.DONE);
        assertThat(saved.getVolume()).isEqualTo(IntroVolume.FULL);
        assertThat(saved.getCostUsd()).isEqualByComparingTo("0.004");
        assertThat(saved.getAiRawOutput()).isEqualTo(ScriptedLlmClient.VALID);
        for (Introduction rest : List.of(r2, r3)) {
            Introduction left = reload(rest);
            assertThat(left.getAnalysisStatus()).isEqualTo(AnalysisStatus.PENDING);
            assertThat(left.getVolume()).isEqualTo(IntroVolume.FULL);
            assertThat(left.getShortReason()).isNull();
        }
        assertThat(llm.joinCallers(Duration.ofSeconds(10)))
                .as("LLM을 부른 작업자가 모두 끝남")
                .isTrue();
        assertThat(llm.requests).hasSize(1);
    }

    @Test
    @Timeout(30)
    void 마감_정리_뒤에_늦게_온_응답도_토큰과_비용은_남긴다() throws Exception {
        DailyRun run = run(DAY1);
        Introduction late = pending(run, "octo/late", 1);
        CountDownLatch release = new CountDownLatch(1);
        llm.on("octo/late", r -> {
            clock.set(DAY1, LocalTime.of(7, 51));
            ScriptedLlmClient.awaitIgnoringInterrupts(release); // 취소 인터럽트를 무시하는 호출
            return costing(10_000);
        });
        LlmAnalyzeStep shortGrace = step(1, true, Duration.ofMillis(100));

        shortGrace.run(run.getId());
        assertThat(reload(late).getAnalysisStatus()).isEqualTo(AnalysisStatus.DEADLINE_PASSED);
        assertThat(reload(late).getCostUsd()).isNull();
        assertThat(reload(late).getAiRawOutput()).isNull();

        release.countDown(); // 정리가 끝난 뒤 응답 도착
        assertThat(llm.joinCallers(Duration.ofSeconds(10)))
                .as("늦은 응답을 저장한 작업자가 끝남")
                .isTrue();
        Introduction saved = reload(late);
        assertThat(saved.getCostUsd()).isEqualByComparingTo("0.04"); // 10000 × $4/M
        assertThat(saved.getInputTokens()).isEqualTo(10_000);
        assertThat(saved.getAiRawOutput()).as("늦게 온 응답의 본문도 비용과 함께 남김 (F-036)").isEqualTo(ScriptedLlmClient.VALID);
        assertThat(saved.getAiFailureReason()).isNull();
        assertThat(saved.getAnalysisStatus()).isEqualTo(AnalysisStatus.DEADLINE_PASSED);
        assertThat(saved.getVolume()).isEqualTo(IntroVolume.SHORT);
        assertThat(saved.getHook()).isNull();
    }
}
