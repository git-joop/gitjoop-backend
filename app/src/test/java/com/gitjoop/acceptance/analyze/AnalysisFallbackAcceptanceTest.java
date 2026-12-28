package com.gitjoop.acceptance.analyze;

import static org.assertj.core.api.Assertions.assertThat;

import com.gitjoop.acceptance.support.FakeGitHubClient.RepoResponse;
import com.gitjoop.acceptance.support.FakeLlmClient.Behavior;
import com.gitjoop.batch.llm.LlmResponse.StopReason;
import com.gitjoop.core.port.AlertType;
import java.math.BigDecimal;
import java.sql.Date;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.LocalTime;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;

/**
 * TE-005: AI 실패 대체(F-024), 분석 마감 07:50(F-025), 하루 비용 한도 $5(F-032), 소개 이력 저장(F-026),
 * 짧은 소개는 실패로 대체될 때만(F-019).
 *
 * <p>AI 분석은 동시 호출 4개(gitjoop.analyze.concurrency 기본값, 01-backend-setup.md §5.1)로 돌므로, 호출 순서에 기대는
 * 확인은 "동시에 이미 나간 호출 수(최대 4)" 범위로 본다.
 */
class AnalysisFallbackAcceptanceTest extends DetailAnalyzeAcceptanceTest {

    private static final int CONCURRENCY = 4;
    private static final Set<String> SHORT_REASONS =
            Set.of("DETAIL_FAILED", "AI_FAILED", "DEADLINE_PASSED", "COST_LIMIT");

    /** 상세 수집까지 끝낸 D1 실행. AI 분석은 테스트가 부른다. */
    private long detailDone() {
        long runId = collectAndSelect(D1);
        detailStep.run(runId);
        return runId;
    }

    private void assertShortWithoutRetry(long runId, int rank, String shortReason) {
        long before = requestsFor(rank).size();
        analyzeStep.run(runId); // 재실행
        assertThat(requestsFor(rank)).as("%s 재요청 없음", repo(rank)).hasSize((int) before);
        assertThat(introduction(runId, rank))
                .containsEntry("volume", "SHORT")
                .containsEntry("short_reason", shortReason)
                .containsEntry("hook", null)
                .containsEntry("one_liner", null);
    }

    private String failureReason(long runId, int rank) {
        return jdbc.queryForObject(
                "select ai_failure_reason from introduction where run_id = ? and rank = ?", String.class, runId, rank);
    }

    // ── F-024 ────────────────────────────────────────────────

    @Test
    void F024_JSON이_아닌_응답은_다시_요청하지_않고_짧은_소개로_저장된다() {
        long runId = detailDone();
        respondWithValidJson();
        llm.forPrompt(promptKey(2), Behavior.success("오늘의 레포는 멋져요"));

        analyzeStep.run(runId);

        assertThat(requestsFor(2)).hasSize(1);
        assertShortWithoutRetry(runId, 2, "AI_FAILED");
        Map<String, Object> intro = introduction(runId, 2);
        assertThat(intro).containsEntry("analysis_status", "FAILED");
        assertThat(intro.get("cost_usd")).as("응답이 온 실패도 비용을 저장").isNotNull();
        assertThat(introduction(runId, 1)).containsEntry("volume", "FULL");
    }

    @Test
    void F024_필수_문자열_칸이_없는_응답은_짧은_소개가_된다() {
        long runId = detailDone();
        respondWithValidJson();
        llm.forPrompt(promptKey(1), Behavior.success("{}"));
        llm.forPrompt(promptKey(2), Behavior.success("""
                {"hook": "제목", "oneLiner": "한 줄", "easyExplanation": "설명", "reason": null}
                """)); // detail 없음
        llm.forPrompt(promptKey(3), Behavior.success("[\"hook\"]")); // JSON 객체가 아님
        llm.forPrompt(promptKey(4), Behavior.success("""
                {"hook": 1, "oneLiner": "한 줄", "easyExplanation": "설명", "reason": null, "detail": {"overview":["자세히"],"sections":[],"extras":[],"recentChanges":[],"who":[],"notes":[]}}
                """)); // hook이 문자열이 아님

        analyzeStep.run(runId);

        for (int rank = 1; rank <= 4; rank++) {
            assertThat(requestsFor(rank)).hasSize(1);
            assertShortWithoutRetry(runId, rank, "AI_FAILED");
        }
        assertThat(failureReason(runId, 4)).isEqualTo("응답을 읽을 수 없음: 문자열 필드가 없음 (hook)");
        assertThat(introduction(runId, 5)).containsEntry("volume", "FULL").containsEntry("analysis_status", "DONE");
    }

    @Test
    void F024_기능_설명이_하나도_없는_전체_소개는_다시_요청하지_않고_짧은_소개로_저장된다() {
        long runId = detailDone();
        respondWithValidJson();
        llm.forPrompt(promptKey(2), Behavior.success("""
                {"hook": "제목", "oneLiner": "한 줄", "easyExplanation": "설명", "reason": null, "detail": {"overview":["자세히"],"sections":[],"extras":["덤"],"recentChanges":[],"who":["누구나"],"notes":["베타"]}}
                """));

        analyzeStep.run(runId);

        assertThat(requestsFor(2)).hasSize(1);
        assertShortWithoutRetry(runId, 2, "AI_FAILED");
        assertThat(failureReason(runId, 2)).isEqualTo("기능 설명이 없음 (detail.sections)");
        assertThat(introduction(runId, 2).get("cost_usd")).isNotNull();
        assertThat(introduction(runId, 1)).containsEntry("volume", "FULL");
    }

    @Test
    void F024_가짜_LlmClient의_기본_응답_빈_객체는_짧은_소개가_된다() {
        long runId = detailDone(); // 가짜 LLM 기본 응답 "{}"

        analyzeStep.run(runId);

        assertThat(introductions(runId).values()).allSatisfy(r -> {
            assertThat(r.get("volume")).isEqualTo("SHORT");
            assertThat(r.get("short_reason")).isEqualTo("AI_FAILED");
        });
    }

    @Test
    void F024_API_호출이_실패하면_다시_요청하지_않고_짧은_소개로_저장된다() {
        long runId = detailDone();
        respondWithValidJson();
        llm.forPrompt(promptKey(4), Behavior.failure());

        analyzeStep.run(runId);

        assertThat(requestsFor(4)).hasSize(1);
        assertShortWithoutRetry(runId, 4, "AI_FAILED");
        assertThat(introduction(runId, 4).get("cost_usd")).as("응답이 없으면 비용 없음").isNull();
    }

    @Test
    void F024_거절이나_최대_토큰으로_끝난_응답은_짧은_소개로_저장된다() {
        long runId = detailDone();
        respondWithValidJson();
        llm.forPrompt(promptKey(1), Behavior.success(validJson(null)).withStopReason(StopReason.REFUSAL));
        llm.forPrompt(promptKey(2), Behavior.success(validJson(null)).withStopReason(StopReason.MAX_TOKENS));

        analyzeStep.run(runId);

        assertShortWithoutRetry(runId, 1, "AI_FAILED");
        assertShortWithoutRetry(runId, 2, "AI_FAILED");
        assertThat(requestsFor(1)).as("BE-106: 거절은 다시 요청 모델로 1번 더(DEC-45)").hasSize(2);
        assertThat(requestsFor(2)).hasSize(1);
    }

    // ── F-025 ────────────────────────────────────────────────

    @Test
    void F025_07시50분을_넘기면_끝나지_않은_레포는_짧은_소개로_저장되고_새_호출이_없다() {
        long runId = detailDone();
        clock.set(D1, LocalTime.of(7, 0));
        respondWithValidJson();
        // 7위 응답이 오는 동안 07:50을 넘긴다. 그 사이 다른 작업자가 꺼낸 8~10위는 응답이 늦어 마감에 걸린다.
        llm.forPrompt(
                promptKey(7),
                Behavior.success(validJson(null))
                        .withSleep(Duration.ofMillis(500))
                        .withAdvanceClock(Duration.ofHours(1)));
        for (int rank = 8; rank <= 10; rank++) {
            llm.forPrompt(promptKey(rank), Behavior.success(validJson(null)).withSleep(Duration.ofSeconds(30)));
        }

        long started = System.nanoTime();
        analyzeStep.run(runId);

        assertThat(Duration.ofNanos(System.nanoTime() - started))
                .as("늦은 응답을 기다리지 않음")
                .isLessThan(Duration.ofSeconds(20));
        for (int rank = 1; rank <= 6; rank++) {
            assertThat(introduction(runId, rank))
                    .as("%s", repo(rank))
                    .containsEntry("volume", "FULL")
                    .containsEntry("analysis_status", "DONE");
        }
        for (int rank = 7; rank <= 10; rank++) {
            assertThat(introduction(runId, rank))
                    .as("%s", repo(rank))
                    .containsEntry("volume", "SHORT")
                    .containsEntry("short_reason", "DEADLINE_PASSED");
        }
        int requests = llm.requests().size();
        analyzeStep.run(runId);
        assertThat(llm.requests()).as("재실행해도 새 호출 없음").hasSize(requests);
        assertThat(IntStream.rangeClosed(1, 10)
                        .map(r -> requestsFor(r).size())
                        .max()
                        .orElseThrow())
                .isLessThanOrEqualTo(1);
    }

    @Test
    void F025_07시50분_이후에_처음_불리면_호출_없이_모두_짧은_소개가_된다() {
        long runId = detailDone();
        respondWithValidJson();
        clock.set(D1, LocalTime.of(7, 50));

        analyzeStep.run(runId);

        assertThat(llm.requests()).isEmpty();
        assertThat(introductions(runId).values()).hasSize(10).allSatisfy(r -> {
            assertThat(r.get("volume")).isEqualTo("SHORT");
            assertThat(r.get("short_reason")).isEqualTo("DEADLINE_PASSED");
        });
    }

    @Test
    void F025_07시50분_직전에는_호출되어_전체_소개가_된다() {
        long runId = detailDone();
        respondWithValidJson();
        clock.set(D1, LocalTime.of(7, 49, 59));

        analyzeStep.run(runId);

        assertThat(llm.requests()).hasSize(10);
        assertThat(introductions(runId).values())
                .allSatisfy(r -> assertThat(r.get("volume")).isEqualTo("FULL"));
    }

    // ── F-032 ────────────────────────────────────────────────

    /** 응답 1개로 $6 (입력 100만 × $4 + 출력 10만 × $20). 한도 $5를 혼자 넘긴다. */
    private static Behavior expensive() {
        return Behavior.success(validJson(null)).withTokens(1_000_000, 100_000);
    }

    @Test
    void F032_누적_비용이_5달러를_넘은_뒤의_레포는_호출되지_않고_짧은_소개가_되며_알림은_1통이다() {
        long runId = detailDone();
        llm.defaultBehavior(expensive());

        analyzeStep.run(runId);

        // 응답 1개로 한도를 넘으므로, 첫 응답 전에 동시에 나간 호출(최대 4개)만 있다
        int called = llm.requests().size();
        assertThat(called).isBetween(1, CONCURRENCY);
        Map<String, Map<String, Object>> intros = introductions(runId);
        assertThat(intros.values().stream()
                        .filter(r -> "COST_LIMIT".equals(r.get("short_reason")))
                        .count())
                .isEqualTo(10 - called);
        for (int rank = CONCURRENCY + 1; rank <= 10; rank++) {
            assertThat(requestsFor(rank)).as("%s 호출 안 됨", repo(rank)).isEmpty();
            assertThat(introduction(runId, rank))
                    .containsEntry("volume", "SHORT")
                    .containsEntry("short_reason", "COST_LIMIT")
                    .containsEntry("analysis_status", "COST_LIMIT");
        }
        assertThat(costLimitAlerts()).isEqualTo(1);
        assertThat(operatorAlerts.ofType(AlertType.AI_COST_LIMIT))
                .singleElement()
                .satisfies(a -> {
                    assertThat(a.firstLine()).startsWith("[깃줍 운영] " + COST_LIMIT_LABEL);
                    assertThat(a.firstLine()).as("TE-040: 알림 종류").isEqualTo("[깃줍 운영] AI 비용 한도 도달 11/24");
                    assertThat(a.message())
                            .as("TE-040: 알림 본문")
                            .startsWith("오늘 누적 AI 비용이 $")
                            .endsWith("를 넘었어요. 남은 저장소는 AI를 부르지 않고 짧은 소개로 넣어요.");
                });
        assertThat(mailSender.sent())
                .as("운영자 알림은 메일로 보내지 않는다 (DEC-26)")
                .noneMatch(m -> m.mail().subject().contains(COST_LIMIT_LABEL));

        // 같은 날 다시 돌려도 호출·알림이 늘지 않는다
        analyzeStep.run(runId);
        assertThat(llm.requests()).hasSize(called);
        assertThat(costLimitAlerts()).isEqualTo(1);
        assertThat(jdbc.queryForObject(
                        "select ai_cost_limit_alerted_at from daily_run where id = ?", Timestamp.class, runId))
                .isNotNull();
    }

    @Test
    void F032_마지막_레포_호출로_5달러를_넘어_남은_레포가_없어도_알림이_1통_간다() {
        // 1~9위는 README가 없어 짧은 소개 → AI 대기 행은 10위 하나뿐
        for (int rank = 1; rank <= 9; rank++) {
            givenRepo(repo(rank), RepoResponse.of(repo(rank)).withReadme(null));
        }
        long runId = detailDone();
        llm.defaultBehavior(expensive());

        analyzeStep.run(runId);

        assertThat(llm.requests()).hasSize(1);
        assertThat(requestsFor(10)).hasSize(1);
        assertThat(introduction(runId, 10)).containsEntry("volume", "FULL");
        assertThat(costLimitAlerts()).isEqualTo(1);

        analyzeStep.run(runId);
        assertThat(costLimitAlerts()).as("같은 날 재실행해도 다시 보내지 않음").isEqualTo(1);
    }

    @Test
    void F032_누적_비용이_5달러_이하면_모두_호출되고_알림이_없다() {
        long runId = detailDone();
        // 응답 1개 $0.5 (입력 12만5천 × $4) → 10개 합 $5.0 = 한도, 넘지 않음
        llm.defaultBehavior(Behavior.success(validJson(null)).withTokens(125_000, 0));

        analyzeStep.run(runId);

        assertThat(llm.requests()).hasSize(10);
        assertThat(jdbc.queryForObject(
                        "select sum(cost_usd) from introduction where run_id = ?", BigDecimal.class, runId))
                .isEqualByComparingTo("5");
        assertThat(costLimitAlerts()).isZero();
        assertThat(introductions(runId).values())
                .allSatisfy(r -> assertThat(r.get("volume")).isEqualTo("FULL"));
    }

    // ── F-019, F-026 ─────────────────────────────────────────

    @Test
    void F019_F026_소개_행에_날짜_순위_소개_분량이_남고_짧은_소개는_실패로_대체된_것뿐이다() {
        givenRepo(repo(2), RepoResponse.of(repo(2)).withReadme(null)); // README 없음
        long runId = collectAndSelect(D1);
        detailStep.run(runId);
        respondWithValidJson();
        llm.forPrompt(promptKey(5), Behavior.success("JSON 아님"));

        analyzeStep.run(runId);

        Map<String, Map<String, Object>> intros = introductions(runId);
        assertThat(intros).hasSize(10);
        assertThat(intros.values()).extracting(r -> r.get("rank")).containsExactly(1, 2, 3, 4, 5, 6, 7, 8, 9, 10);
        assertThat(intros.values()).allSatisfy(r -> {
            assertThat(r.get("run_date")).isEqualTo(Date.valueOf(D1));
            assertThat(r.get("planned_volume")).isEqualTo("FULL");
            assertThat(r.get("volume")).isIn("FULL", "SHORT");
            if ("SHORT".equals(r.get("volume"))) {
                assertThat((String) r.get("short_reason")).isIn(SHORT_REASONS);
            } else {
                assertThat(r.get("short_reason")).isNull();
            }
        });
        assertThat(intros.get(repo(2))).containsEntry("volume", "SHORT").containsEntry("short_reason", "DETAIL_FAILED");
        assertThat(intros.get(repo(5))).containsEntry("volume", "SHORT").containsEntry("short_reason", "AI_FAILED");
        assertThat(intros.values().stream()
                        .filter(r -> "FULL".equals(r.get("volume")))
                        .count())
                .isEqualTo(8);
    }

    @Test
    void F026_소개_이력이_날마다_쌓여_레포별로_조회된다() {
        respondWithValidJson();
        runDay(D1);
        llm.reset();
        llm.forPrompt(promptKey(1), Behavior.failure()); // D2의 1위는 계속 있는 레포라 AI 요청 없이 한 줄
        respondWithValidJson();
        runDay(D2);

        List<Map<String, Object>> history = jdbc.queryForList("""
                select d.run_date, i.rank, i.volume from introduction i
                join daily_run d on d.id = i.run_id join repository r on r.id = i.repo_id
                where r.full_name = ? order by d.run_date
                """, repo(1));
        assertThat(history).hasSize(2);
        assertThat(history.get(0))
                .containsEntry("run_date", Date.valueOf(D1))
                .containsEntry("rank", 1)
                .containsEntry("volume", "FULL");
        assertThat(history.get(1))
                .containsEntry("run_date", Date.valueOf(D2))
                .containsEntry("rank", 1)
                .containsEntry("volume", "LINE");
    }
}
