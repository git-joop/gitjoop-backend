package com.gitjoop.batch.analyze;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.gitjoop.batch.llm.AnalysisUsage;
import com.gitjoop.batch.llm.LlmClientException;
import com.gitjoop.batch.llm.LlmRequest;
import com.gitjoop.batch.llm.LlmResponse;
import com.gitjoop.core.config.CoreConfiguration;
import com.gitjoop.core.config.GitjoopProperties;
import com.gitjoop.core.intro.AnalysisStatus;
import com.gitjoop.core.intro.DetailDoc;
import com.gitjoop.core.intro.DetailDocJson;
import com.gitjoop.core.intro.IntroVolume;
import com.gitjoop.core.intro.Introduction;
import com.gitjoop.core.intro.IntroductionRepository;
import com.gitjoop.core.intro.ShortReason;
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
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZonedDateTime;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * BE-040: 다시 분석의 저장 규칙 (02-architecture.md §6.5 "다시 분석", F-038). AI 분석 단계와 같은 입력·판정·비용 계산을 쓰고,
 * 성공이면 전체 소개로 바꾸고, 실패면 소개 내용·분량은 그대로 두고 실패 이유·본문만 바꾸며, 비용은 더한다.
 * 날짜 잠금·그날 상태·결과 enum은 {@code batch.admin}의 테스트가 본다.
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
class ReanalyzerTest {

    static final LocalDate DAY = LocalDate.of(2026, 11, 24);
    static final String REFUSED = "거절합니다";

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

    Reanalyzer reanalyzer;
    DailyRun run;

    @BeforeEach
    void setUp() {
        new DatabaseCleaner(jdbc).clean();
        llm.reset();
        alerts.sent.clear();
        reanalyzer = new Reanalyzer(llm, inputs, writer, costs, properties);
        clock.set(DAY, LocalTime.of(5, 0));
        run = runs.save(new DailyRun(DAY, DailyRunStatus.ANALYZING, clock.instant()));
        snapshots.save(new TrendingSnapshot(run, TrendingPeriod.DAILY, true, 25, clock.instant()));
        clock.set(DAY, LocalTime.of(6, 30));
    }

    Introduction pending(String fullName, int rank, boolean detailSuccess) {
        String[] parts = fullName.split("/", -1);
        Repo repo = repos.save(new Repo(parts[0], parts[1], DAY, clock.instant()));
        entries.save(new TrendingEntry(
                snapshots.findByRun(run).orElseThrow(), repo, rank, fullName + " 설명", "Go", 10_000, 100));
        RepoDetailSnapshot d = new RepoDetailSnapshot(
                repo,
                run,
                DetailScope.FULL,
                detailSuccess,
                ZonedDateTime.of(DAY.atTime(6, 0), CoreConfiguration.ZONE).toInstant());
        d.setReadme("# " + fullName);
        details.save(d);
        Introduction intro = new Introduction(run, repo, rank, IntroVolume.FULL, clock.instant());
        intro.setTop10(true);
        return introductions.save(intro);
    }

    Introduction reload(Introduction intro) {
        return introductions.findById(intro.getId()).orElseThrow();
    }

    static LlmResponse response(String hook, LlmResponse.StopReason stop, long in, long out) {
        String text = stop == LlmResponse.StopReason.END_TURN ? """
                {"hook":"%s","oneLiner":"새 한 줄","easyExplanation":"새 쉽게","reason":null,"detail":{"overview":["새 자세히"],"sections":[{"title":"이렇게 써요","blocks":[{"type":"paragraph","text":"명령 하나로 시작해요"}]}],"extras":[],"recentChanges":[],"who":[],"notes":[]}}""".formatted(hook) : REFUSED;
        return new LlmResponse(text, stop, in, out);
    }

    BigDecimal cost(LlmResponse response) {
        return AnalysisUsage.of(LlmRequest.Model.MAIN, response, properties.llm())
                .cost();
    }

    @Test
    void AI_실패_짧은_소개를_다시_분석해_성공하면_전체_소개가_되고_비용은_더해진다() {
        Introduction intro = pending("octo/cat", 1, true);
        LlmResponse refused = response(null, LlmResponse.StopReason.MAX_TOKENS, 900, 10);
        llm.on("octo/cat", r -> refused);
        step.run(run.getId()); // 정기 배치: AI 실패 짧은 소개
        jdbc.update("update introduction set final_volume = 'SHORT' where id = ?", intro.getId()); // 메일 준비가 고정함
        Introduction before = reload(intro);
        assertThat(before.getShortReason()).isEqualTo(ShortReason.AI_FAILED);
        clock.set(DAY.plusDays(1), LocalTime.of(10, 0));
        LlmResponse ok = response("새 훅", LlmResponse.StopReason.END_TURN, 1_000, 500);
        llm.on("octo/cat", r -> ok);

        assertThat(reanalyzer.reanalyze(intro.getId())).isEqualTo(Reanalyzer.Outcome.DONE);

        Introduction after = reload(intro);
        assertThat(after.getVolume()).isEqualTo(IntroVolume.FULL);
        assertThat(after.getFinalVolume()).isEqualTo(IntroVolume.FULL);
        assertThat(after.getShortReason()).isNull();
        assertThat(after.getAnalysisStatus()).isEqualTo(AnalysisStatus.DONE);
        assertThat(after.getHook()).isEqualTo("새 훅");
        assertThat(after.getOneLiner()).isEqualTo("새 한 줄");
        assertThat(after.getEasyExplanation()).isEqualTo("새 쉽게");
        assertThat(after.getDetail()).isNull();
        assertThat(DetailDocJson.read(after.getDetailDoc()))
                .contains(new DetailDoc(
                        DetailDoc.BLOCKS,
                        List.of(
                                DetailDoc.Section.of("어떤 프로젝트인가요", List.of("새 자세히"), null),
                                DetailDoc.Section.of("이렇게 써요", List.of("명령 하나로 시작해요"), null))));
        assertThat(after.getEvidenceIds()).isEqualTo("[]");
        assertThat(after.getReason()).isNull();
        assertThat(after.getAiRawOutput()).isEqualTo(ok.text());
        assertThat(after.getAiFailureReason()).isNull();
        assertThat(after.getCostUsd()).isEqualByComparingTo(cost(refused).add(cost(ok)));
        assertThat(after.getInputTokens()).isEqualTo(1_900);
        assertThat(after.getOutputTokens()).isEqualTo(510);
        assertThat(after.getAnalyzedAt()).isEqualTo(clock.instant());
        assertThat(alerts.sent).as("운영자 알림 없음").isEmpty();
    }

    @Test
    void 전체_소개를_다시_분석했는데_refusal이면_글과_분량은_그대로이고_실패_이유와_본문만_바뀌며_비용이_더해진다() {
        Introduction intro = pending("octo/dog", 1, true);
        LlmResponse first = response("처음 훅", LlmResponse.StopReason.END_TURN, 1_000, 500);
        llm.on("octo/dog", r -> first);
        step.run(run.getId());
        LlmResponse refused = response(null, LlmResponse.StopReason.REFUSAL, 700, 3);
        llm.on("octo/dog", r -> refused);

        assertThat(reanalyzer.reanalyze(intro.getId())).isEqualTo(Reanalyzer.Outcome.AI_FAILED);

        Introduction after = reload(intro);
        assertThat(after.getHook()).isEqualTo("처음 훅");
        assertThat(after.getOneLiner()).isEqualTo("새 한 줄"); // 처음 응답의 값 그대로
        assertThat(after.getVolume()).isEqualTo(IntroVolume.FULL);
        assertThat(after.getShortReason()).isNull();
        assertThat(after.getAnalysisStatus()).isEqualTo(AnalysisStatus.DONE);
        assertThat(after.getAiFailureReason()).isEqualTo("claude-opus-5-5 거절(분류 없음) 뒤 claude-opus-4-8: 거절(분류 없음)");
        assertThat(after.getAiRawOutput()).isEqualTo(REFUSED);
        assertThat(after.getCostUsd())
                .isEqualByComparingTo(cost(first)
                        .add(cost(refused))
                        .add(AnalysisUsage.of(LlmRequest.Model.FALLBACK, refused, properties.llm())
                                .cost()));
    }

    @Test
    void BE_053_전체_소개를_다시_분석했는데_max_tokens나_읽을_수_없는_응답이면_글과_분량은_그대로이고_AI_FAILED다() {
        Introduction maxed = pending("octo/max", 1, true);
        Introduction unreadable = pending("octo/text", 2, true);
        LlmResponse first = response("처음 훅", LlmResponse.StopReason.END_TURN, 1_000, 500);
        llm.on("octo/max", r -> first);
        llm.on("octo/text", r -> first);
        step.run(run.getId());
        LlmResponse cut = new LlmResponse("{\"hook\":\"잘", LlmResponse.StopReason.MAX_TOKENS, 800, 16_000);
        LlmResponse notJson = ScriptedLlmClient.ok("죄송하지만 JSON이 아니에요");
        llm.on("octo/max", r -> cut);
        llm.on("octo/text", r -> notJson);

        assertThat(reanalyzer.reanalyze(maxed.getId())).isEqualTo(Reanalyzer.Outcome.AI_FAILED);
        assertThat(reanalyzer.reanalyze(unreadable.getId())).isEqualTo(Reanalyzer.Outcome.AI_FAILED);

        Introduction afterMax = reload(maxed);
        Introduction afterText = reload(unreadable);
        for (Introduction after : List.of(afterMax, afterText)) {
            assertThat(after.getHook()).isEqualTo("처음 훅");
            assertThat(after.getOneLiner()).isEqualTo("새 한 줄");
            assertThat(after.getVolume()).isEqualTo(IntroVolume.FULL);
            assertThat(after.getShortReason()).isNull();
            assertThat(after.getAnalysisStatus()).isEqualTo(AnalysisStatus.DONE);
        }
        assertThat(afterMax.getAiFailureReason()).isEqualTo("응답이 MAX_TOKENS로 끝남");
        assertThat(afterMax.getAiRawOutput()).isEqualTo(cut.text());
        assertThat(afterMax.getCostUsd()).isEqualByComparingTo(cost(first).add(cost(cut)));
        assertThat(afterText.getAiFailureReason()).startsWith("응답을 읽을 수 없음: JSON이 아님");
        assertThat(afterText.getAiRawOutput()).isEqualTo(notJson.text());
        assertThat(afterText.getCostUsd()).isEqualByComparingTo(cost(first).add(cost(notJson)));
        assertThat(alerts.sent).as("운영자 알림 없음").isEmpty();
    }

    @Test
    void BE_043_이전_줄글이_있는_행을_다시_분석하면_detail_doc만_새_형식으로_채우고_줄글은_그대로다() {
        Introduction intro = pending("octo/old", 1, true);
        Introduction failing = pending("octo/fail", 2, true);
        jdbc.update(
                "update introduction set analysis_status = 'DONE', hook = '이전 훅', detail = '이전 줄글' where id in (?, ?)",
                intro.getId(),
                failing.getId());
        String previousDoc =
                "{\"version\":1,\"sections\":[{\"title\":\"이전 소제목\",\"paragraphs\":[\"이전 문단\"],\"flow\":null}]}";
        jdbc.update("update introduction set detail_doc = ? where id = ?", previousDoc, failing.getId());
        llm.on("octo/old", r -> response("새 훅", LlmResponse.StopReason.END_TURN, 1_000, 500));
        llm.on("octo/fail", r -> response(null, LlmResponse.StopReason.REFUSAL, 700, 3));

        assertThat(reanalyzer.reanalyze(intro.getId())).isEqualTo(Reanalyzer.Outcome.DONE);
        assertThat(reanalyzer.reanalyze(failing.getId())).isEqualTo(Reanalyzer.Outcome.AI_FAILED);

        Introduction after = reload(intro);
        assertThat(after.getDetail()).isEqualTo("이전 줄글");
        assertThat(DetailDocJson.read(after.getDetailDoc()))
                .contains(new DetailDoc(
                        DetailDoc.BLOCKS,
                        List.of(
                                DetailDoc.Section.of("어떤 프로젝트인가요", List.of("새 자세히"), null),
                                DetailDoc.Section.of("이렇게 써요", List.of("명령 하나로 시작해요"), null))));
        Introduction afterFailure = reload(failing);
        assertThat(afterFailure.getDetail()).isEqualTo("이전 줄글");
        assertThat(afterFailure.getDetailDoc()).isEqualTo(previousDoc);
        assertThat(afterFailure.getHook()).isEqualTo("이전 훅");
    }

    @Test
    void BE_123_다시_분석한_행만_버전_2가_되고_다른_행의_전에_저장된_글은_글자까지_그대로다() {
        Introduction target = pending("octo/target", 1, true);
        Introduction other = pending("octo/other", 2, true);
        String stored =
                "{\"version\":1,\"sections\":[{\"title\":\"어떤 프로젝트인가요\",\"paragraphs\":[\"가\"],\"flow\":null}]}";
        jdbc.update(
                "update introduction set analysis_status = 'DONE', hook = '이전 훅', reason = '이전 이유',"
                        + " evidence_ids = '[\"release:v1\"]', detail_doc = ?",
                stored);
        llm.on("octo/target", r -> response("새 훅", LlmResponse.StopReason.END_TURN, 1_000, 500));

        assertThat(reanalyzer.reanalyze(target.getId())).isEqualTo(Reanalyzer.Outcome.DONE);

        assertThat(reload(target).getDetailDoc()).startsWith("{\"version\":2,");
        assertThat(reload(target).getEvidenceIds()).isEqualTo("[]");
        Introduction untouched = reload(other);
        assertThat(untouched.getDetailDoc()).isEqualTo(stored);
        assertThat(untouched.getHook()).isEqualTo("이전 훅");
        assertThat(untouched.getReason()).isEqualTo("이전 이유");
        assertThat(untouched.getEvidenceIds()).isEqualTo("[\"release:v1\"]");
    }

    @Test
    void BE_125_다시_분석한_행만_최근에_바뀐_점이_새_버전부터_저장되고_이미_저장된_행은_글자까지_그대로다() {
        Introduction target = pending("octo/target", 1, true);
        Introduction other = pending("octo/other", 2, true);
        releases.save(new Release(
                target.getRepo(), "v3", "v3", "노트", null, Instant.parse("2026-11-10T03:00:00Z"), clock.instant()));
        String stored = "{\"version\":2,\"sections\":[{\"title\":\"최근에 바뀐 점\",\"blocks\":["
                + "{\"type\":\"release\",\"version\":\"v1\",\"date\":\"2026-06-30\",\"items\":[\"옛것\"]},"
                + "{\"type\":\"release\",\"version\":\"v2\",\"date\":\"2026-08-08\",\"items\":[\"새것\"]}]}]}";
        jdbc.update("update introduction set analysis_status = 'DONE', hook = '이전 훅', detail_doc = ?", stored);
        llm.on("octo/target", r -> ScriptedLlmClient.ok("""
                {"hook":"새 훅","oneLiner":"한 줄","easyExplanation":"쉽게","reason":null,"detail":{
                   "overview":["소개"],"sections":[{"title":"이렇게 써요","blocks":[{"type":"paragraph","text":"명령 하나로 시작해요"}]}],"extras":[],
                   "recentChanges":[{"version":"v2","date":"2026-07-06","items":["가"]},
                                    {"version":"v1","date":"2026-06-30","items":["나"]},
                                    {"version":"v3","date":"2026-08-08","items":["다"]}],
                   "who":[],"notes":[]}}"""));

        assertThat(reanalyzer.reanalyze(target.getId())).isEqualTo(Reanalyzer.Outcome.DONE);

        DetailDoc after = DetailDocJson.read(reload(target).getDetailDoc()).orElseThrow();
        assertThat(after.sections().getLast())
                .isEqualTo(new DetailDoc.Section(
                        "최근에 바뀐 점",
                        List.of(
                                new DetailDoc.Release("v3", LocalDate.of(2026, 8, 8), List.of("다")),
                                new DetailDoc.Release("v2", LocalDate.of(2026, 7, 6), List.of("가")),
                                new DetailDoc.Release("v1", LocalDate.of(2026, 6, 30), List.of("나")))));
        assertThat(reload(other).getDetailDoc()).isEqualTo(stored);
    }

    @Test
    void BE_102_다시_분석하면_목차_이름과_쉬운_설명이_새_응답_값으로_바뀐다() {
        Introduction intro = pending("octo/cat", 1, true);
        llm.on("octo/cat", r -> ScriptedLlmClient.ok(LlmAnalyzeStepTest.labeled("\"label\":\"처음 이름\",", "처음 설명")));
        step.run(run.getId());
        assertThat(reload(intro).getLabel()).isEqualTo("처음 이름");

        llm.on(
                "octo/cat",
                r -> ScriptedLlmClient.ok(LlmAnalyzeStepTest.labeled("\"label\":\"새 이름\",", "새 첫째\\n\\n새 둘째")));
        assertThat(reanalyzer.reanalyze(intro.getId())).isEqualTo(Reanalyzer.Outcome.DONE);

        assertThat(reload(intro).getLabel()).isEqualTo("새 이름");
        assertThat(reload(intro).getEasyExplanation()).isEqualTo("새 첫째\n\n새 둘째");

        llm.on("octo/cat", r -> ScriptedLlmClient.ok(LlmAnalyzeStepTest.labeled("", "한 문단")));
        assertThat(reanalyzer.reanalyze(intro.getId())).isEqualTo(Reanalyzer.Outcome.DONE);

        assertThat(reload(intro).getLabel()).as("새 응답에 없으면 이전 이름을 남기지 않음").isNull();
    }

    /** BE-108: 다음 달에 다시 분석해도 며칠 전은 소개 행의 날짜(11/24)로 센다. */
    @Test
    void BE_108_다시_분석은_소개_행의_날짜로_며칠_전인지_세고_길이_경고를_남긴다() {
        Introduction intro = pending("octo/cat", 1, true);
        for (String[] release : new String[][] {{"v2", "2026-11-10T03:00:00Z"}, {"v1", "2026-11-09T03:00:00Z"}}) {
            releases.save(new Release(
                    intro.getRepo(), release[0], release[0], "노트", null, Instant.parse(release[1]), clock.instant()));
        }
        clock.set(DAY.plusDays(30), LocalTime.of(10, 0));
        String label = "나".repeat(30);
        llm.on(
                "octo/cat",
                r -> ScriptedLlmClient.ok(LlmAnalyzeStepTest.withReason("새 기능")
                        .replace("\"oneLiner\"", "\"label\":\"" + label + "\",\"oneLiner\"")));

        List<String> warnings = LlmAnalyzeStepTest.lengthWarnings(
                () -> assertThat(reanalyzer.reanalyze(intro.getId())).isEqualTo(Reanalyzer.Outcome.DONE));

        assertThat(llm.requestFor("octo/cat").userPrompt()).contains("오늘 기준 14일 전", "오늘 기준 15일 전");
        Introduction after = reload(intro);
        assertThat(after.getEvidenceIds()).isEqualTo("[]");
        assertThat(after.getReason()).isEqualTo("새 기능");
        assertThat(after.getLabel()).isEqualTo(label);
        assertThat(LlmAnalyzeStepTest.titles(after)).contains("최근에 바뀐 점");
        assertThat(warnings).containsExactly("AI 글 길이 초과 (octo/cat): label 30자 > 25자");
    }

    /** BE-108 빈틈: 저장할 때 허용 근거가 있는지가 아니라 입력에 변화가 있는지로 정한다. */
    @Test
    void BE_108_14일보다_오래된_릴리스만_있는_소개를_다시_분석해도_최근에_바뀐_점이_저장된다() {
        Introduction intro = pending("octo/cat", 1, true);
        releases.save(new Release(
                intro.getRepo(), "v1", "v1", "노트", null, Instant.parse("2026-10-01T00:00:00Z"), clock.instant()));
        llm.on("octo/cat", r -> ScriptedLlmClient.ok(LlmAnalyzeStepTest.withReason("다른 점")));

        assertThat(reanalyzer.reanalyze(intro.getId())).isEqualTo(Reanalyzer.Outcome.DONE);

        Introduction after = reload(intro);
        assertThat(after.getEvidenceIds()).isEqualTo("[]");
        assertThat(after.getReason()).isEqualTo("다른 점");
        assertThat(LlmAnalyzeStepTest.titles(after)).contains("최근에 바뀐 점");
    }

    @Test
    void BE_110_다시_분석은_소개_행의_날짜로_CHANGELOG_최근_항목을_고른다() {
        Introduction intro = pending("octo/cat", 1, true);
        jdbc.update("update repo_detail_snapshot set changelog = ?", LlmAnalyzeStepTest.CHANGELOG_AROUND_14_DAYS);
        clock.set(DAY.plusDays(30), LocalTime.of(10, 0));
        llm.on("octo/cat", r -> ScriptedLlmClient.ok(LlmAnalyzeStepTest.withReason("새 기능")));

        assertThat(reanalyzer.reanalyze(intro.getId())).isEqualTo(Reanalyzer.Outcome.DONE);

        assertThat(llm.requestFor("octo/cat").userPrompt())
                .contains("### 2.1.0 (2026-11-10, 오늘 기준 14일 전)")
                .doesNotContain("2.0.0");
        Introduction after = reload(intro);
        assertThat(after.getEvidenceIds()).isEqualTo("[]");
        assertThat(after.getReason()).isEqualTo("새 기능");
        assertThat(LlmAnalyzeStepTest.titles(after)).contains("최근에 바뀐 점");
    }

    @Test
    void 호출이_실패하면_본문과_비용은_그대로이고_실패_이유만_바뀐다() {
        Introduction intro = pending("octo/owl", 1, true);
        LlmResponse first = response("처음 훅", LlmResponse.StopReason.END_TURN, 1_000, 500);
        llm.on("octo/owl", r -> first);
        step.run(run.getId());
        llm.on("octo/owl", r -> {
            throw new LlmClientException("연결 끊김", null);
        });

        assertThat(reanalyzer.reanalyze(intro.getId())).isEqualTo(Reanalyzer.Outcome.AI_FAILED);

        Introduction after = reload(intro);
        assertThat(after.getHook()).isEqualTo("처음 훅");
        assertThat(after.getAiFailureReason()).isEqualTo("호출 실패: 연결 끊김");
        assertThat(after.getAiRawOutput()).isEqualTo(first.text());
        assertThat(after.getCostUsd()).isEqualByComparingTo(cost(first));
    }

    @Test
    void 입력은_AI_분석_단계가_보낸_요청과_같고_상세_수집이_실패한_레포는_빈_값이다() {
        Introduction ok = pending("octo/cat", 1, true);
        Introduction noDetail = pending("octo/dog", 2, false);
        documents.save(new RepoDetailDocument(
                details.findAll().stream()
                        .filter(d -> d.getRepo().getId().equals(ok.getRepo().getId()))
                        .findFirst()
                        .orElseThrow(),
                1,
                RepoDocumentKind.START,
                "docs/start.md",
                "문서 본문"));
        noDetail.downgradeToShort(ShortReason.DETAIL_FAILED, AnalysisStatus.NOT_REQUIRED, clock.instant());
        introductions.save(noDetail);
        step.run(run.getId());
        LlmRequest sent = llm.requestFor("octo/cat");

        assertThat(sent.userPrompt()).contains("<repo_doc path=\"docs/start.md\">\n문서 본문\n</repo_doc>");
        assertThat(reanalyzer.request(ok.getId())).contains(sent);
        assertThat(reanalyzer.request(noDetail.getId())).isEmpty();
        assertThat(reanalyzer.request(-1)).isEmpty();
        assertThatThrownBy(() -> reanalyzer.reanalyze(noDetail.getId())).isInstanceOf(IllegalStateException.class);
    }

    /** 관리 페이지 A4는 {@link Reanalyzer#request}를 그대로 보여 준다. */
    @Test
    void BE_131_긴_README의_뒤쪽은_분석과_A4와_다시_분석의_입력에_똑같이_있다() {
        Introduction intro = pending("octo/cat", 1, true);
        String readme = AnalysisPromptReadmeTailTest.HEAD + "## Telemetry\n\nWe collect usage data.\n";
        jdbc.update("update repo_detail_snapshot set readme = ?", readme);

        step.run(run.getId());
        LlmRequest sent = llm.requestFor("octo/cat");
        llm.requests.clear();

        assertThat(sent.userPrompt())
                .contains(
                        "## README 뒤쪽에서 골라낸 부분 (1곳)\n",
                        "\n<readme_part heading=\"Telemetry\">\nWe collect usage data.\n</readme_part>\n");
        assertThat(reanalyzer.request(intro.getId())).as("A4").contains(sent);
        assertThat(reanalyzer.reanalyze(intro.getId())).isEqualTo(Reanalyzer.Outcome.DONE);
        assertThat(llm.requests).as("다시 분석").containsExactly(sent);
    }

    @Test
    void BE_131_다시_분석도_who에_남은_글이_없으면_경고_한_줄을_남기고_저장한다() {
        Introduction intro = pending("octo/cat", 1, true);
        llm.on("octo/cat", r -> ScriptedLlmClient.ok(LlmAnalyzeStepTest.withWho("[]")));

        List<String> warnings = LlmAnalyzeStepTest.lengthWarnings(
                () -> assertThat(reanalyzer.reanalyze(intro.getId())).isEqualTo(Reanalyzer.Outcome.DONE));

        assertThat(LlmAnalyzeStepTest.titles(reload(intro))).contains("알아 둘 점").doesNotContain("누구에게 맞나요");
        assertThat(warnings).containsExactly("AI 글 빠짐 (octo/cat): detail.who");
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("com.gitjoop.batch.analyze.AnalysisVerdictTest#기능_설명이_없는_글")
    void BE_133_다시_분석한_글에_기능_설명이_없으면_AI_FAILED이고_있던_글은_그대로이며_비용은_더해진다(String name, String body) {
        Introduction intro = pending("octo/cat", 1, true);
        LlmResponse first = response("처음 훅", LlmResponse.StopReason.END_TURN, 1_000, 500);
        llm.on("octo/cat", r -> first);
        step.run(run.getId());
        Introduction before = reload(intro);
        LlmResponse empty = new LlmResponse(body, LlmResponse.StopReason.END_TURN, 700, 300);
        llm.on("octo/cat", r -> empty);

        List<String> warnings = LlmAnalyzeStepTest.lengthWarnings(
                () -> assertThat(reanalyzer.reanalyze(intro.getId())).isEqualTo(Reanalyzer.Outcome.AI_FAILED));

        Introduction after = reload(intro);
        assertThat(after.getHook()).isEqualTo("처음 훅");
        assertThat(after.getVolume()).isEqualTo(IntroVolume.FULL);
        assertThat(after.getAnalysisStatus()).isEqualTo(AnalysisStatus.DONE);
        assertSameArticle(after, before);
        assertThat(after.getAiFailureReason()).isEqualTo("기능 설명이 없음 (detail.sections)");
        assertThat(after.getAiRawOutput()).isEqualTo(body);
        assertThat(after.getInputTokens()).isEqualTo(1_700);
        assertThat(after.getOutputTokens()).isEqualTo(800);
        assertThat(after.getCostUsd()).isEqualByComparingTo(cost(first).add(cost(empty)));
        assertThat(costs.spentInDb(run.getId())).as("그날 누적").isEqualByComparingTo(after.getCostUsd());
        assertThat(llm.requestsFor("octo/cat")).as("분석 1번, 다시 분석 1번").isEqualTo(2);
        assertThat(warnings).as("AI 글 빠짐 로그").isEmpty();
    }

    @Test
    void BE_133_짧은_소개를_다시_분석한_글에_기능_설명이_없으면_분석_상태와_짧은_소개_사유가_그대로다() {
        Introduction intro = pending("octo/cat", 1, true);
        clock.set(DAY, LocalTime.of(7, 50));
        step.run(run.getId());
        Introduction before = reload(intro);
        assertThat(before.getShortReason()).isEqualTo(ShortReason.DEADLINE_PASSED);
        LlmResponse empty = ScriptedLlmClient.ok(AnalysisVerdictTest.body("[]", AnalysisVerdictTest.OTHERS));
        llm.on("octo/cat", r -> empty);

        assertThat(reanalyzer.reanalyze(intro.getId())).isEqualTo(Reanalyzer.Outcome.AI_FAILED);

        Introduction after = reload(intro);
        assertThat(after.getVolume()).isEqualTo(IntroVolume.SHORT);
        assertThat(after.getShortReason()).isEqualTo(ShortReason.DEADLINE_PASSED);
        assertThat(after.getAnalysisStatus()).isEqualTo(AnalysisStatus.DEADLINE_PASSED);
        assertSameArticle(after, before);
        assertThat(after.getAiFailureReason()).isEqualTo("기능 설명이 없음 (detail.sections)");
        assertThat(after.getAiRawOutput()).isEqualTo(empty.text());
        assertThat(after.getCostUsd()).isEqualByComparingTo(cost(empty));
    }

    /** 소개 글·분량·분석 상태·짧은 소개 사유가 다시 분석하기 전과 같다. */
    static void assertSameArticle(Introduction after, Introduction before) {
        assertThat(after)
                .usingRecursiveComparison()
                .comparingOnlyFields(
                        "hook",
                        "label",
                        "oneLiner",
                        "easyExplanation",
                        "reason",
                        "evidenceIds",
                        "detail",
                        "detailDoc",
                        "volume",
                        "finalVolume",
                        "analysisStatus",
                        "shortReason")
                .isEqualTo(before);
    }

    @Test
    void 누적_비용이_한도와_같으면_넘지_않고_크면_넘는다() {
        Introduction intro = pending("octo/cat", 1, true);
        BigDecimal limit = properties.llm().dailyCostLimitUsd();
        jdbc.update("update introduction set cost_usd = ? where id = ?", limit, intro.getId());
        assertThat(reanalyzer.overCostLimit(run.getId())).isFalse();

        jdbc.update(
                "update introduction set cost_usd = ? where id = ?",
                limit.add(new BigDecimal("0.000001")),
                intro.getId());
        assertThat(reanalyzer.overCostLimit(run.getId())).isTrue();
    }

    @Test
    void 없는_소개_행은_다시_분석하지_않는다() {
        assertThatThrownBy(() -> reanalyzer.reanalyze(Long.MAX_VALUE)).isInstanceOf(IllegalStateException.class);
        assertThat(llm.requests).isEmpty();
    }
}
