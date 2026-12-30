package com.gitjoop.batch.analyze;

import static org.assertj.core.api.Assertions.assertThat;

import com.gitjoop.batch.llm.LlmClientException;
import com.gitjoop.batch.llm.LlmRequest;
import com.gitjoop.batch.llm.LlmResponse;
import com.gitjoop.core.config.CoreConfiguration;
import com.gitjoop.core.config.GitjoopProperties;
import com.gitjoop.core.intro.AnalysisStatus;
import com.gitjoop.core.intro.EntryKind;
import com.gitjoop.core.intro.IntroVolume;
import com.gitjoop.core.intro.Introduction;
import com.gitjoop.core.intro.IntroductionRepository;
import com.gitjoop.core.intro.ShortReason;
import com.gitjoop.core.port.AlertType;
import com.gitjoop.core.repo.Repo;
import com.gitjoop.core.repo.RepoDetailSnapshot;
import com.gitjoop.core.repo.RepoDetailSnapshotRepository;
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
import java.math.RoundingMode;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZonedDateTime;
import java.util.Arrays;
import java.util.List;
import java.util.function.Function;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * BE-106 수용 기준: AI가 거절(refusal)하면 다시 요청 모델(Claude Opus 4.8)로 1번 더 부른다(DEC-45). AI 분석 단계와 다시 분석의
 * 호출 횟수, 비용(모델별 단가·청구되지 않는 거절), 저장하는 모델·거절 칸, 실패 이유를 본다 (01-backend-setup.md §5.1,
 * 02-architecture.md §4.1·§6.5).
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
class RefusalFallbackTest {

    static final LocalDate DAY = LocalDate.of(2026, 11, 24);
    static final String MAIN = "claude-opus-5-6";
    static final String FALLBACK = "claude-opus-4-8";
    static final String EXPLANATION = "이 요청은 사이버 보안 분류기에 걸렸어요";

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
        alerts.attempts = 0;
        alerts.failNext = false;
        reanalyzer = new Reanalyzer(llm, inputs, writer, costs, properties);
        clock.set(DAY, LocalTime.of(5, 0));
        run = runs.save(new DailyRun(DAY, DailyRunStatus.ANALYZING, clock.instant()));
        snapshots.save(new TrendingSnapshot(run, TrendingPeriod.DAILY, true, 25, clock.instant()));
        clock.set(DAY, LocalTime.of(6, 30));
    }

    Introduction pending(String fullName, int rank) {
        String[] parts = fullName.split("/", -1);
        Repo repo = repos.save(new Repo(parts[0], parts[1], DAY, clock.instant()));
        entries.save(new TrendingEntry(
                snapshots.findByRun(run).orElseThrow(), repo, rank, fullName + " 설명", "Go", 10_000, 100));
        RepoDetailSnapshot d = new RepoDetailSnapshot(
                repo,
                run,
                true,
                ZonedDateTime.of(DAY.atTime(6, 0), CoreConfiguration.ZONE).toInstant());
        d.setReadme("# " + fullName);
        details.save(d);
        Introduction intro = new Introduction(run, repo, rank, IntroVolume.FULL, clock.instant());
        return introductions.save(intro);
    }

    Introduction reload(Introduction intro) {
        return introductions.findById(intro.getId()).orElseThrow();
    }

    static LlmResponse refusal(String category, long inputTokens, long outputTokens) {
        return new LlmResponse("", LlmResponse.StopReason.REFUSAL, inputTokens, outputTokens, category, EXPLANATION);
    }

    static LlmResponse ok(String hook) {
        return new LlmResponse(
                ScriptedLlmClient.VALID.replace("\"hook\":\"제목\"", "\"hook\":\"" + hook + "\""),
                LlmResponse.StopReason.END_TURN,
                1_000,
                500);
    }

    /** 주 모델 요청에는 {@code main}, 다시 요청에는 {@code fallback}을 돌려준다. */
    static Function<LlmRequest, LlmResponse> byModel(LlmResponse main, LlmResponse fallback) {
        return r -> r.model() == LlmRequest.Model.MAIN ? main : fallback;
    }

    /** 단가(100만 토큰당 USD)로 계산한 비용. 소수 6자리. */
    static BigDecimal price(long inputTokens, long outputTokens, int inputPrice, int outputPrice) {
        return BigDecimal.valueOf(inputTokens * inputPrice + outputTokens * outputPrice)
                .divide(BigDecimal.valueOf(1_000_000), 6, RoundingMode.HALF_UP);
    }

    /** {@code lastIntro}에 전체 소개로 공개됐고 오늘 README가 바뀌어 다시 돌아온 대기 행. */
    Introduction returning(String fullName, int rank, LocalDate lastIntro) {
        String[] parts = fullName.split("/", -1);
        Repo repo = repos.save(new Repo(parts[0], parts[1], lastIntro, clock.instant()));
        DailyRun before = runs.save(new DailyRun(lastIntro, DailyRunStatus.SENT, clock.instant()));
        TrendingSnapshot beforeSnapshot =
                snapshots.save(new TrendingSnapshot(before, TrendingPeriod.DAILY, true, 25, clock.instant()));
        entries.save(new TrendingEntry(beforeSnapshot, repo, rank, fullName + " 설명", "Go", 10_000, 100));
        RepoDetailSnapshot old = new RepoDetailSnapshot(
                repo,
                before,
                true,
                ZonedDateTime.of(lastIntro.atTime(6, 0), CoreConfiguration.ZONE).toInstant());
        old.setReadme("# " + fullName + "\n\n설치 방법\n");
        details.save(old);
        Introduction first = new Introduction(before, repo, rank, IntroVolume.FULL, clock.instant());
        first.recordEntry(EntryKind.FIRST, lastIntro, null, null);
        first.recordAnalysis("첫 소개", null, "그때의 한 줄", "쉽게", null, "[]", "{}", clock.instant());
        introductions.save(first);

        entries.save(new TrendingEntry(
                snapshots.findByRun(run).orElseThrow(), repo, rank, fullName + " 설명", "Go", 20_000, 300));
        RepoDetailSnapshot today = new RepoDetailSnapshot(
                repo,
                run,
                true,
                ZonedDateTime.of(DAY.atTime(6, 0), CoreConfiguration.ZONE).toInstant());
        today.setReadme("# " + fullName + "\n\n설치 방법\n\n브라우저 확장 지원\n");
        details.save(today);
        Introduction intro = new Introduction(run, repo, rank, IntroVolume.RETURN, clock.instant());
        intro.recordEntry(EntryKind.RETURNED, DAY, 2, lastIntro);
        return introductions.save(intro);
    }

    // ── AI 분석 단계 ─────────────────────────────────────

    @Test
    void 주_모델이_cyber로_거절하고_다시_요청이_정상이면_전체_소개이고_다시_요청_모델과_거절이_저장된다() {
        Introduction intro = pending("octo/cat", 1);
        LlmResponse refused = refusal("cyber", 2_000, 0);
        LlmResponse answered = ok("다시 요청 훅");
        llm.on("octo/cat", byModel(refused, answered));

        step.run(run.getId());

        assertThat(llm.requests).hasSize(2);
        LlmRequest first = llm.requests.get(0);
        LlmRequest second = llm.requests.get(1);
        assertThat(first.model()).isEqualTo(LlmRequest.Model.MAIN);
        assertThat(second).as("모델만 다르고 프롬프트·스키마·max_tokens가 같다").isEqualTo(first.toFallback());

        Introduction saved = reload(intro);
        assertThat(saved.getAnalysisStatus()).isEqualTo(AnalysisStatus.DONE);
        assertThat(saved.getVolume()).isEqualTo(IntroVolume.FULL);
        assertThat(saved.getHook()).isEqualTo("다시 요청 훅");
        assertThat(saved.getAiModel()).isEqualTo(FALLBACK);
        assertThat(saved.getRefusalModel()).isEqualTo(MAIN);
        assertThat(saved.getRefusalCategory()).isEqualTo("cyber");
        assertThat(saved.getRefusalExplanation()).isEqualTo(EXPLANATION);
        assertThat(saved.getAiFailureReason()).isNull();
        assertThat(saved.getAiRawOutput()).as("마지막 응답").isEqualTo(answered.text());

        // 비용 = 0(청구되지 않는 거절) + 다시 요청 토큰 × $5/$25, 토큰은 두 응답의 합
        assertThat(saved.getCostUsd()).isEqualByComparingTo(price(1_000, 500, 5, 25));
        assertThat(saved.getInputTokens()).isEqualTo(3_000);
        assertThat(saved.getOutputTokens()).isEqualTo(500);
        assertThat(costs.spentInDb(run.getId())).as("하루 AI 비용").isEqualByComparingTo(price(1_000, 500, 5, 25));
    }

    @Test
    void 다시_돌아온_레포도_거절_뒤_다시_요청이_정상이면_다시_돌아온_소개로_저장된다() {
        Introduction intro = returning("octo/back", 1, DAY.minusDays(10));
        LlmResponse answered = new LlmResponse(
                "{\"hook\":\"다시 요청으로 돌아온 훅\",\"reason\":\"브라우저 확장이 생겼어요.\",\"evidenceIds\":[\"readme\"]}",
                LlmResponse.StopReason.END_TURN,
                1_000,
                500);
        llm.on("octo/back", byModel(refusal("cyber", 2_000, 0), answered));

        step.run(run.getId());

        assertThat(llm.requests).hasSize(2);
        assertThat(llm.requests.get(0).systemPrompt()).isEqualTo(AnalysisPrompt.RETURN_SYSTEM_PROMPT);
        assertThat(llm.requests.get(1)).isEqualTo(llm.requests.get(0).toFallback());
        Introduction saved = reload(intro);
        assertThat(saved.getAnalysisStatus()).isEqualTo(AnalysisStatus.DONE);
        assertThat(saved.getVolume()).isEqualTo(IntroVolume.RETURN);
        assertThat(saved.getShortReason()).isNull();
        assertThat(saved.getHook()).isEqualTo("다시 요청으로 돌아온 훅");
        assertThat(saved.getOneLiner()).isEqualTo("그때의 한 줄");
        assertThat(saved.getAiFailureReason()).isNull();
        assertThat(saved.getAiModel()).isEqualTo(FALLBACK);
        assertThat(saved.getRefusalModel()).isEqualTo(MAIN);
        assertThat(saved.getRefusalCategory()).isEqualTo("cyber");
        assertThat(saved.getCostUsd()).isEqualByComparingTo(price(1_000, 500, 5, 25));
    }

    @Test
    void 주_모델_거절이_bio이거나_출력이_있거나_처음_보는_분류면_그_거절은_주_모델_단가로_청구된다() {
        Introduction bio = pending("octo/bio", 1);
        Introduction partial = pending("octo/partial", 2);
        Introduction unknown = pending("octo/unknown", 3);
        Introduction none = pending("octo/none", 4);
        llm.on("octo/bio", byModel(refusal("bio", 2_000, 0), ok("훅")));
        llm.on("octo/partial", byModel(refusal("cyber", 2_000, 30), ok("훅")));
        llm.on("octo/unknown", byModel(refusal("brand_new_category", 2_000, 0), ok("훅")));
        llm.on("octo/none", byModel(refusal(null, 2_000, 0), ok("훅")));

        step.run(run.getId());

        BigDecimal fallback = price(1_000, 500, 5, 25);
        assertThat(reload(bio).getCostUsd())
                .isEqualByComparingTo(price(2_000, 0, 4, 20).add(fallback));
        assertThat(reload(partial).getCostUsd())
                .isEqualByComparingTo(price(2_000, 30, 4, 20).add(fallback));
        assertThat(reload(unknown).getCostUsd())
                .isEqualByComparingTo(price(2_000, 0, 4, 20).add(fallback));
        assertThat(reload(none).getCostUsd()).as("분류 없음·출력 0은 청구되지 않음").isEqualByComparingTo(fallback);
        assertThat(reload(none).getRefusalCategory()).isNull();
        assertThat(costs.spentInDb(run.getId()))
                .as("하루 AI 비용은 모델별 단가와 청구되지 않는 거절 0을 반영")
                .isEqualByComparingTo(price(4_000, 30, 4, 20)
                        .add(price(2_000, 0, 4, 20))
                        .add(fallback.multiply(BigDecimal.valueOf(4))));
    }

    @Test
    void 다시_요청도_거절이면_AI_FAILED_짧은_소개이고_호출은_정확히_2번이다() {
        Introduction intro = pending("octo/cat", 1);
        llm.on("octo/cat", byModel(refusal("cyber", 2_000, 0), refusal(null, 1_500, 0)));

        step.run(run.getId());

        assertThat(llm.requestsFor("octo/cat")).isEqualTo(2);
        Introduction saved = reload(intro);
        assertThat(saved.getAnalysisStatus()).isEqualTo(AnalysisStatus.FAILED);
        assertThat(saved.getShortReason()).isEqualTo(ShortReason.AI_FAILED);
        assertThat(saved.getVolume()).isEqualTo(IntroVolume.SHORT);
        assertThat(saved.getAiFailureReason()).isEqualTo(MAIN + " 거절(cyber) 뒤 " + FALLBACK + ": 거절(분류 없음)");
        assertThat(saved.getAiModel()).isEqualTo(FALLBACK);
        assertThat(saved.getRefusalModel()).as("거절 칸은 주 모델의 거절").isEqualTo(MAIN);
        assertThat(saved.getRefusalCategory()).isEqualTo("cyber");
        assertThat(saved.getCostUsd()).isEqualByComparingTo(BigDecimal.ZERO);
        assertThat(saved.getInputTokens()).isEqualTo(3_500);

        step.run(run.getId());
        assertThat(llm.requests).as("재실행해도 더 부르지 않음").hasSize(2);
    }

    @Test
    void 다시_요청이_max_tokens_읽을_수_없음_호출_오류면_AI_FAILED이고_이유에_앞의_거절이_붙는다() {
        Introduction maxed = pending("octo/max", 1);
        Introduction text = pending("octo/text", 2);
        Introduction error = pending("octo/error", 3);
        LlmResponse refused = refusal("cyber", 2_000, 0);
        llm.on("octo/max", byModel(refused, new LlmResponse("{\"hook\":", LlmResponse.StopReason.MAX_TOKENS, 1, 9)));
        llm.on("octo/text", byModel(refused, ScriptedLlmClient.ok("JSON이 아니에요")));
        llm.on("octo/error", r -> {
            if (r.model() == LlmRequest.Model.MAIN) {
                return refused;
            }
            throw new LlmClientException("Claude 호출 실패 (HTTP 529, request-id 없음): overloaded");
        });

        step.run(run.getId());

        String prefix = MAIN + " 거절(cyber) 뒤 " + FALLBACK + ": ";
        assertThat(reload(maxed).getAiFailureReason()).isEqualTo(prefix + "응답이 MAX_TOKENS로 끝남");
        assertThat(reload(text).getAiFailureReason()).startsWith(prefix + "응답을 읽을 수 없음: JSON이 아님");
        assertThat(reload(error).getAiFailureReason())
                .isEqualTo(prefix + "호출 실패: Claude 호출 실패 (HTTP 529, request-id 없음): overloaded");
        for (Introduction intro : List.of(maxed, text, error)) {
            Introduction saved = reload(intro);
            assertThat(saved.getShortReason()).isEqualTo(ShortReason.AI_FAILED);
            assertThat(saved.getRefusalCategory()).isEqualTo("cyber");
        }
        assertThat(reload(error).getAiModel()).as("응답이 없으면 마지막 응답(거절)의 모델").isEqualTo(MAIN);
        assertThat(reload(error).getInputTokens()).isEqualTo(2_000);
        assertThat(llm.requests).hasSize(6);
    }

    @Test
    void 첫_거절_뒤_07시50분이_지났으면_다시_부르지_않고_DEADLINE_PASSED이며_거절_칸은_채워진다() {
        Introduction intro = pending("octo/cat", 1);
        llm.on("octo/cat", r -> {
            clock.set(DAY, LocalTime.of(7, 50));
            return refusal("cyber", 2_000, 0);
        });

        step.run(run.getId());

        assertThat(llm.requests).hasSize(1);
        Introduction saved = reload(intro);
        assertThat(saved.getAnalysisStatus()).isEqualTo(AnalysisStatus.DEADLINE_PASSED);
        assertThat(saved.getShortReason()).isEqualTo(ShortReason.DEADLINE_PASSED);
        assertThat(saved.getAiFailureReason()).isNull();
        assertThat(saved.getRefusalModel()).isEqualTo(MAIN);
        assertThat(saved.getRefusalCategory()).isEqualTo("cyber");
        assertThat(saved.getRefusalExplanation()).isEqualTo(EXPLANATION);
    }

    @Test
    void 첫_거절_비용으로_누적이_한도를_넘으면_다시_부르지_않고_COST_LIMIT이며_한도_알림을_보낸다() {
        Introduction intro = pending("octo/cat", 1);
        Introduction next = pending("octo/next", 2);
        // bio 거절은 청구된다: 130만 토큰 × $4/M = $5.2 > $5
        llm.on("octo/cat", byModel(refusal("bio", 1_300_000, 0), ok("훅")));

        step.run(run.getId());

        assertThat(llm.requests).hasSize(1);
        Introduction saved = reload(intro);
        assertThat(saved.getAnalysisStatus()).isEqualTo(AnalysisStatus.COST_LIMIT);
        assertThat(saved.getShortReason()).isEqualTo(ShortReason.COST_LIMIT);
        assertThat(saved.getAiFailureReason()).isNull();
        assertThat(saved.getRefusalModel()).isEqualTo(MAIN);
        assertThat(saved.getRefusalCategory()).isEqualTo("bio");
        assertThat(saved.getCostUsd()).isEqualByComparingTo(price(1_300_000, 0, 4, 20));
        assertThat(reload(next).getShortReason()).isEqualTo(ShortReason.COST_LIMIT);
        assertThat(alerts.sent)
                .extracting(LlmAnalyzeStepTest.RecordingAlerts.Sent::type)
                .containsExactly(AlertType.AI_COST_LIMIT);
    }

    @Test
    @Timeout(20)
    void 다시_요청_호출_중에_07시50분이_지나면_그_호출을_취소하고_거절_칸은_채워진다() {
        Introduction intro = pending("octo/slow", 1);
        llm.on("octo/slow", r -> {
            if (r.model() == LlmRequest.Model.MAIN) {
                return refusal("cyber", 2_000, 0);
            }
            clock.set(DAY, LocalTime.of(7, 51));
            ScriptedLlmClient.sleep(Duration.ofSeconds(60)); // 마감 감시가 인터럽트로 깨운다
            return ok("늦은 훅");
        });

        step.run(run.getId());

        assertThat(llm.requests).hasSize(2);
        Introduction saved = reload(intro);
        assertThat(saved.getAnalysisStatus()).isEqualTo(AnalysisStatus.DEADLINE_PASSED);
        assertThat(saved.getHook()).isNull();
        assertThat(saved.getRefusalCategory()).isEqualTo("cyber");
        assertThat(saved.getAiModel()).isEqualTo(MAIN);
    }

    // ── 다시 분석 (F-038) ───────────────────────────────

    @Test
    void 다시_분석에서_거절_뒤_다시_요청이_성공하면_소개가_바뀌고_DONE이며_비용이_더해진다() {
        Introduction intro = pending("octo/cat", 1);
        llm.on("octo/cat", r -> new LlmResponse("{\"hook\":", LlmResponse.StopReason.MAX_TOKENS, 1_000, 16_000));
        step.run(run.getId());
        BigDecimal before = reload(intro).getCostUsd();
        assertThat(reload(intro).getShortReason()).isEqualTo(ShortReason.AI_FAILED);
        llm.on("octo/cat", byModel(refusal("cyber", 2_000, 0), ok("다시 분석 훅")));

        assertThat(reanalyzer.reanalyze(intro.getId())).isEqualTo(Reanalyzer.Outcome.DONE);

        Introduction after = reload(intro);
        assertThat(after.getHook()).isEqualTo("다시 분석 훅");
        assertThat(after.getVolume()).isEqualTo(IntroVolume.FULL);
        assertThat(after.getAiFailureReason()).isNull();
        assertThat(after.getAiModel()).isEqualTo(FALLBACK);
        assertThat(after.getRefusalModel()).isEqualTo(MAIN);
        assertThat(after.getRefusalCategory()).isEqualTo("cyber");
        assertThat(after.getRefusalExplanation()).isEqualTo(EXPLANATION);
        assertThat(after.getCostUsd()).isEqualByComparingTo(before.add(price(1_000, 500, 5, 25)));
        assertThat(llm.requestsFor("octo/cat")).isEqualTo(3);
    }

    @Test
    void 다시_분석에서_거절_비용으로_한도를_넘으면_다시_부르지_않고_AI_FAILED이며_소개_내용은_그대로다() {
        Introduction intro = pending("octo/cat", 1);
        llm.on("octo/cat", r -> ok("처음 훅"));
        step.run(run.getId());
        llm.on("octo/cat", byModel(refusal("bio", 1_300_000, 0), ok("다시 분석 훅")));

        assertThat(reanalyzer.reanalyze(intro.getId())).isEqualTo(Reanalyzer.Outcome.AI_FAILED);

        assertThat(llm.requestsFor("octo/cat")).as("다시 요청 모델은 부르지 않음").isEqualTo(2);
        Introduction after = reload(intro);
        assertThat(after.getHook()).isEqualTo("처음 훅");
        assertThat(after.getAnalysisStatus()).isEqualTo(AnalysisStatus.DONE);
        assertThat(after.getVolume()).isEqualTo(IntroVolume.FULL);
        assertThat(after.getAiFailureReason()).isEqualTo(MAIN + " 거절(bio) 뒤 비용 한도로 다시 요청하지 않음");
        assertThat(after.getAiModel()).isEqualTo(MAIN);
        assertThat(after.getRefusalCategory()).isEqualTo("bio");
    }

    @Test
    void 다시_분석에서_거절이_없으면_모델은_주_모델이고_거절_칸을_비운다() {
        Introduction intro = pending("octo/cat", 1);
        llm.on("octo/cat", byModel(refusal("cyber", 2_000, 0), ok("처음 훅")));
        step.run(run.getId());
        assertThat(reload(intro).getRefusalCategory()).isEqualTo("cyber");
        llm.on("octo/cat", r -> ok("다시 분석 훅"));

        assertThat(reanalyzer.reanalyze(intro.getId())).isEqualTo(Reanalyzer.Outcome.DONE);

        Introduction after = reload(intro);
        assertThat(after.getAiModel()).isEqualTo(MAIN);
        assertThat(after.getRefusalModel()).isNull();
        assertThat(after.getRefusalCategory()).isNull();
        assertThat(after.getRefusalExplanation()).isNull();
    }

    @Test
    void 다시_분석의_첫_호출이_응답_없이_실패하면_이전_거절_칸을_비우고_모델과_비용은_그대로다() {
        Introduction intro = pending("octo/cat", 1);
        llm.on("octo/cat", byModel(refusal("bio", 2_000, 0), ok("처음 훅")));
        step.run(run.getId());
        Introduction before = reload(intro);
        assertThat(before.getRefusalModel()).isEqualTo(MAIN);
        assertThat(before.getRefusalCategory()).isEqualTo("bio");
        assertThat(before.getRefusalExplanation()).isEqualTo(EXPLANATION);
        llm.on("octo/cat", r -> {
            throw new LlmClientException("Claude 호출 실패 (HTTP 529, request-id 없음): overloaded");
        });

        assertThat(reanalyzer.reanalyze(intro.getId())).isEqualTo(Reanalyzer.Outcome.AI_FAILED);

        Introduction after = reload(intro);
        assertThat(after.getAiFailureReason()).isEqualTo("호출 실패: Claude 호출 실패 (HTTP 529, request-id 없음): overloaded");
        assertThat(after.getRefusalModel()).as("이번 다시 분석에는 거절이 없음").isNull();
        assertThat(after.getRefusalCategory()).isNull();
        assertThat(after.getRefusalExplanation()).isNull();
        assertThat(after.getAiModel()).as("응답이 없으면 그대로").isEqualTo(FALLBACK);
        assertThat(after.getHook()).isEqualTo("처음 훅");
        assertThat(after.getCostUsd()).isEqualByComparingTo(before.getCostUsd());
        assertThat(after.getInputTokens()).isEqualTo(before.getInputTokens());
        assertThat(after.getAiRawOutput()).isEqualTo(before.getAiRawOutput());
        assertThat(after.getAnalyzedAt()).isEqualTo(before.getAnalyzedAt());
    }

    // ── 기능 설명이 없는 글 (BE-133, DEC-54) ─────────────

    static final String NO_FEATURES_AFTER_REFUSAL =
            "claude-opus-5-6 거절(cyber) 뒤 claude-opus-4-8: 기능 설명이 없음 (detail.sections)";

    static LlmResponse withoutFeatures() {
        return ScriptedLlmClient.ok(AnalysisVerdictTest.body("[]", AnalysisVerdictTest.OTHERS));
    }

    @Test
    void BE_133_다시_요청_모델의_글에_기능_설명이_없으면_짧은_소개이고_두_호출의_비용과_거절_칸이_남는다() {
        Introduction intro = pending("octo/cat", 1);
        // 출력이 있는 거절은 청구된다
        llm.on("octo/cat", byModel(refusal("cyber", 2_000, 30), withoutFeatures()));

        step.run(run.getId());

        assertThat(llm.requests)
                .extracting(LlmRequest::model)
                .containsExactly(LlmRequest.Model.MAIN, LlmRequest.Model.FALLBACK);
        Introduction saved = reload(intro);
        assertThat(saved.getVolume()).isEqualTo(IntroVolume.SHORT);
        assertThat(saved.getShortReason()).isEqualTo(ShortReason.AI_FAILED);
        assertThat(saved.getAnalysisStatus()).isEqualTo(AnalysisStatus.FAILED);
        assertThat(saved.getAiFailureReason()).isEqualTo(NO_FEATURES_AFTER_REFUSAL);
        assertThat(saved.getAiRawOutput()).isEqualTo(withoutFeatures().text());
        assertThat(saved.getAiModel()).isEqualTo(FALLBACK);
        assertThat(saved.getRefusalModel()).isEqualTo(MAIN);
        assertThat(saved.getRefusalCategory()).isEqualTo("cyber");
        assertThat(saved.getRefusalExplanation()).isEqualTo(EXPLANATION);
        assertThat(saved.getInputTokens()).isEqualTo(3_000);
        assertThat(saved.getOutputTokens()).isEqualTo(530);
        BigDecimal both = price(2_000, 30, 4, 20).add(price(1_000, 500, 5, 25));
        assertThat(saved.getCostUsd()).isEqualByComparingTo(both);
        assertThat(costs.spentInDb(run.getId())).as("그날 누적").isEqualByComparingTo(both);
    }

    @Test
    void BE_133_다시_분석에서_다시_요청_모델의_글에_기능_설명이_없으면_AI_FAILED이고_있던_글은_그대로다() {
        Introduction intro = pending("octo/cat", 1);
        llm.on("octo/cat", r -> ok("처음 훅"));
        step.run(run.getId());
        Introduction before = reload(intro);
        llm.on("octo/cat", byModel(refusal("cyber", 2_000, 30), withoutFeatures()));

        assertThat(reanalyzer.reanalyze(intro.getId())).isEqualTo(Reanalyzer.Outcome.AI_FAILED);

        assertThat(llm.requestsFor("octo/cat")).as("분석 1번, 다시 분석 2번").isEqualTo(3);
        Introduction after = reload(intro);
        assertThat(after.getHook()).isEqualTo("처음 훅");
        assertThat(after.getVolume()).isEqualTo(IntroVolume.FULL);
        ReanalyzerTest.assertSameArticle(after, before);
        assertThat(after.getAiFailureReason()).isEqualTo(NO_FEATURES_AFTER_REFUSAL);
        assertThat(after.getAiRawOutput()).isEqualTo(withoutFeatures().text());
        assertThat(after.getAiModel()).isEqualTo(FALLBACK);
        assertThat(after.getRefusalModel()).isEqualTo(MAIN);
        assertThat(after.getRefusalCategory()).isEqualTo("cyber");
        assertThat(after.getInputTokens()).isEqualTo(4_000);
        assertThat(after.getOutputTokens()).isEqualTo(1_030);
        assertThat(after.getCostUsd())
                .isEqualByComparingTo(
                        before.getCostUsd().add(price(2_000, 30, 4, 20)).add(price(1_000, 500, 5, 25)));
    }

    // ── 형식 맞추기 실패 (BE-161, DEC-14) ────────────────

    static final String SCHEMA_FAILURE = "응답이 정해진 형식에 맞지 않음 (schema_enforcement_failed)";
    static final String VALID_RETURN =
            "{\"hook\":\"돌아온 훅\",\"reason\":\"브라우저 확장이 생겼어요.\",\"evidenceIds\":[\"readme\"]}";
    static final String CUT = "{\"hook\":\"잘";

    static LlmResponse schemaFailed(String text) {
        return new LlmResponse(text, LlmResponse.StopReason.SCHEMA_FAILED, 2_000, 700);
    }

    static Stream<Arguments> 형식_맞추기_실패_본문() {
        return Stream.of(
                Arguments.of("스키마에 맞게 읽히는 JSON", ScriptedLlmClient.VALID, VALID_RETURN),
                Arguments.of("잘린 JSON", CUT, CUT));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("형식_맞추기_실패_본문")
    void BE_161_형식_맞추기_실패면_전체_소개도_다시_돌아온_소개도_1번만_부르고_AI_FAILED_짧은_소개다(String name, String full, String returned) {
        Introduction first = pending("octo/cat", 1);
        Introduction back = returning("octo/back", 2, DAY.minusDays(10));
        llm.on("octo/cat", r -> schemaFailed(full));
        llm.on("octo/back", r -> schemaFailed(returned));

        step.run(run.getId());

        assertThat(llm.requestsFor("octo/cat")).isEqualTo(1);
        assertThat(llm.requestsFor("octo/back")).isEqualTo(1);
        assertThat(llm.requestFor("octo/back").systemPrompt()).isEqualTo(AnalysisPrompt.RETURN_SYSTEM_PROMPT);
        BigDecimal cost = price(2_000, 700, 4, 20);
        for (Introduction intro : List.of(first, back)) {
            Introduction saved = reload(intro);
            assertThat(saved.getAnalysisStatus()).isEqualTo(AnalysisStatus.FAILED);
            assertThat(saved.getVolume()).isEqualTo(IntroVolume.SHORT);
            assertThat(saved.getShortReason()).isEqualTo(ShortReason.AI_FAILED);
            assertThat(saved.getAiFailureReason()).isEqualTo(SCHEMA_FAILURE);
            assertThat(saved.getAiModel()).isEqualTo(MAIN);
            assertThat(saved.getRefusalModel()).isNull();
            assertThat(saved.getInputTokens()).isEqualTo(2_000);
            assertThat(saved.getOutputTokens()).isEqualTo(700);
            assertThat(saved.getCostUsd()).isEqualByComparingTo(cost);
            assertThat(Arrays.asList(
                            saved.getHook(),
                            saved.getLabel(),
                            saved.getOneLiner(),
                            saved.getEasyExplanation(),
                            saved.getReason(),
                            saved.getEvidenceIds(),
                            saved.getDetailDoc()))
                    .as("AI 글 칸")
                    .containsOnlyNulls();
        }
        assertThat(reload(first).getAiRawOutput()).isEqualTo(full);
        assertThat(reload(back).getAiRawOutput()).isEqualTo(returned);
        assertThat(costs.spentInDb(run.getId())).as("그날 누적").isEqualByComparingTo(cost.add(cost));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("형식_맞추기_실패_본문")
    void BE_161_다시_분석이_형식_맞추기_실패면_1번만_부르고_있던_글과_분량이_그대로다(String name, String full, String returned) {
        Introduction first = pending("octo/cat", 1);
        Introduction back = returning("octo/back", 2, DAY.minusDays(10));
        llm.on("octo/cat", r -> ok("처음 훅"));
        llm.on("octo/back", r -> ScriptedLlmClient.ok(VALID_RETURN.replace("돌아온 훅", "처음 돌아온 훅")));
        step.run(run.getId());
        Introduction firstBefore = reload(first);
        Introduction backBefore = reload(back);
        assertThat(firstBefore.getHook()).isEqualTo("처음 훅");
        assertThat(backBefore.getHook()).isEqualTo("처음 돌아온 훅");
        assertThat(backBefore.getVolume()).isEqualTo(IntroVolume.RETURN);
        llm.on("octo/cat", r -> schemaFailed(full));
        llm.on("octo/back", r -> schemaFailed(returned));

        assertThat(reanalyzer.reanalyze(first.getId())).isEqualTo(Reanalyzer.Outcome.AI_FAILED);
        assertThat(reanalyzer.reanalyze(back.getId())).isEqualTo(Reanalyzer.Outcome.AI_FAILED);

        assertThat(llm.requestsFor("octo/cat")).as("분석 1번, 다시 분석 1번").isEqualTo(2);
        assertThat(llm.requestsFor("octo/back")).as("분석 1번, 다시 분석 1번").isEqualTo(2);
        assertReanalysisSchemaFailed(reload(first), firstBefore, full);
        assertReanalysisSchemaFailed(reload(back), backBefore, returned);
    }

    static void assertReanalysisSchemaFailed(Introduction after, Introduction before, String rawOutput) {
        ReanalyzerTest.assertSameArticle(after, before);
        assertThat(after.getAiFailureReason()).isEqualTo(SCHEMA_FAILURE);
        assertThat(after.getAiRawOutput()).isEqualTo(rawOutput);
        assertThat(after.getInputTokens()).isEqualTo(before.getInputTokens() + 2_000);
        assertThat(after.getOutputTokens()).isEqualTo(before.getOutputTokens() + 700);
        assertThat(after.getCostUsd()).isEqualByComparingTo(before.getCostUsd().add(price(2_000, 700, 4, 20)));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("형식_맞추기_실패_본문")
    void BE_161_거절_뒤_다시_요청이_형식_맞추기_실패면_더_부르지_않고_이유에_앞의_거절이_붙는다(String name, String full, String returned) {
        Introduction first = pending("octo/cat", 1);
        Introduction again = pending("octo/again", 2);
        llm.on("octo/cat", byModel(refusal("cyber", 1_000, 0), schemaFailed(full)));
        llm.on("octo/again", r -> ok("처음 훅"));
        step.run(run.getId());
        Introduction before = reload(again);
        llm.on("octo/again", byModel(refusal("cyber", 1_000, 0), schemaFailed(full)));

        assertThat(reanalyzer.reanalyze(again.getId())).isEqualTo(Reanalyzer.Outcome.AI_FAILED);

        String reason = "claude-opus-5-6 거절(cyber) 뒤 claude-opus-4-8: 응답이 정해진 형식에 맞지 않음 (schema_enforcement_failed)";
        assertThat(llm.requestsFor("octo/cat")).isEqualTo(2);
        Introduction saved = reload(first);
        assertThat(saved.getShortReason()).isEqualTo(ShortReason.AI_FAILED);
        assertThat(saved.getHook()).isNull();
        assertThat(saved.getAiFailureReason()).isEqualTo(reason);
        assertThat(saved.getAiRawOutput()).isEqualTo(full);
        assertThat(saved.getAiModel()).isEqualTo(FALLBACK);
        assertThat(saved.getRefusalModel()).isEqualTo(MAIN);
        assertThat(saved.getCostUsd()).isEqualByComparingTo(price(2_000, 700, 5, 25));

        assertThat(llm.requestsFor("octo/again")).as("분석 1번, 다시 분석 2번").isEqualTo(3);
        Introduction after = reload(again);
        ReanalyzerTest.assertSameArticle(after, before);
        assertThat(after.getAiFailureReason()).isEqualTo(reason);
        assertThat(after.getCostUsd()).isEqualByComparingTo(before.getCostUsd().add(price(2_000, 700, 5, 25)));
    }
}
