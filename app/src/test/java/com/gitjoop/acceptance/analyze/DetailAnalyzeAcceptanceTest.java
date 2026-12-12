package com.gitjoop.acceptance.analyze;

import com.gitjoop.acceptance.support.AcceptanceTest;
import com.gitjoop.acceptance.support.FakeGitHubClient.RepoResponse;
import com.gitjoop.acceptance.support.FakeLlmClient.Behavior;
import com.gitjoop.acceptance.support.TestData;
import com.gitjoop.acceptance.support.TrendingFixtures;
import com.gitjoop.batch.analyze.AnalyzeStep;
import com.gitjoop.batch.analyze.LlmRequest;
import com.gitjoop.batch.collect.CollectStep;
import com.gitjoop.batch.collect.TrendingItem;
import com.gitjoop.batch.detail.DetailStep;
import com.gitjoop.batch.detail.GitHubRelease;
import com.gitjoop.batch.select.SelectStep;
import com.gitjoop.core.run.DailyRunStatus;
import com.gitjoop.core.view.AlertType;
import java.time.Instant;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * TE-005 상세 수집·AI 분석 인수 테스트의 공용 도우미.
 *
 * <p>하루를 "그날 05:00으로 시계 맞춤 → {@code daily_run} 생성 → {@link CollectStep#run} → {@link SelectStep#run}"으로
 * 준비하고, 상세 수집({@link DetailStep#run})과 AI 분석({@link AnalyzeStep#run})은 테스트가 시각을 정해 부른다.
 * 상태 전이는 스케줄러(BE-012) 몫이라 여기서는 단계만 직접 부른다(02-architecture.md §2.3). 단계는 상태를 보지 않는다.
 *
 * <p>가짜 GitHub는 탑10 레포마다 기본 응답(README 있음)을 정해 둔다. 가짜 LLM의 기본 응답은 {@code {}}라
 * 짧은 소개가 되므로, 전체 소개를 기대하는 테스트는 {@link #respondWithValidJson()}으로 스키마에 맞는 응답을 준다
 * (01-backend-setup.md §5.1, gitjoop-docs#50).
 */
abstract class DetailAnalyzeAcceptanceTest extends AcceptanceTest {

    protected static final LocalDate D1 = LocalDate.of(2026, 11, 24);
    protected static final LocalDate D2 = LocalDate.of(2026, 11, 25);

    /** 비용 한도 알림 제목에 들어가는 문구 (02-architecture.md §2.4). */
    protected static final String COST_LIMIT_LABEL = AlertType.AI_COST_LIMIT.label();

    @Autowired
    protected CollectStep collectStep;

    @Autowired
    protected SelectStep selectStep;

    @Autowired
    protected DetailStep detailStep;

    @Autowired
    protected AnalyzeStep analyzeStep;

    /** 탑10 레포 이름 (순위순). */
    protected static String repo(int rank) {
        return TrendingFixtures.item(rank).fullName();
    }

    /** 사용자 프롬프트에서 레포를 정확히 가리키는 글자 (owner1/repo1이 owner10/repo10에 걸리지 않게). */
    protected static String promptKey(int rank) {
        return "- 이름: " + repo(rank) + "\n";
    }

    /** 그날 05:00에 수집·선별까지 돌린다. 탑10 레포는 가짜 GitHub 기본 응답이 없으면 정한다. 실행 ID를 돌려준다. */
    protected long collectAndSelect(LocalDate date, List<TrendingItem> items) {
        for (TrendingItem item : items) {
            if (item.rank() <= 10 && !githubResponses.containsKey(item.fullName())) {
                givenRepo(item.fullName(), RepoResponse.of(item.fullName()));
            }
        }
        trending.respondWith(items);
        clock.set(date, TestData.COLLECT_TIME);
        long runId = data.run(date, DailyRunStatus.COLLECTING).getId();
        if (collectStep.run(runId) != CollectStep.Result.SUCCESS) {
            throw new IllegalStateException("수집이 실패함: " + date);
        }
        selectStep.run(runId);
        return runId;
    }

    protected long collectAndSelect(LocalDate date) {
        return collectAndSelect(date, TrendingFixtures.normal());
    }

    /** 그날 05:00 수집·선별 → 같은 시각에 상세 수집 → AI 분석. */
    protected long runDay(LocalDate date) {
        long runId = collectAndSelect(date);
        detailStep.run(runId);
        analyzeStep.run(runId);
        return runId;
    }

    private final Map<String, RepoResponse> githubResponses = new HashMap<>();

    /** 가짜 GitHub 응답을 정하고 기억한다 (다음 날 응답을 바꿀 때 덮어씀). */
    protected RepoResponse givenRepo(String fullName, RepoResponse response) {
        githubResponses.put(fullName, response);
        return github.givenRepo(fullName, response);
    }

    /** 모든 요청에 스키마에 맞는 응답을 준다. 근거는 없음(reason null). */
    protected void respondWithValidJson() {
        llm.defaultBehavior(Behavior.success(validJson(null)));
    }

    /** 스키마에 맞는 응답 (planning/03 §4.4 출력 필드). */
    protected static String validJson(String reason, String... evidenceIds) {
        String ids = java.util.Arrays.stream(evidenceIds)
                .map(id -> "\"" + id + "\"")
                .collect(Collectors.joining(", ", "[", "]"));
        return """
                {"hook": "생긴 지 6일 된 신인이 단숨에 1위로",
                 "oneLiner": "회의록을 AI가 대신 정리해 주는 도구예요.",
                 "easyExplanation": "회의를 녹음해 두면 할 일을 뽑아 줘요.",
                 "reason": %s,
                 "evidenceIds": %s,
                 "detail": {"overview":{"paragraphs":["자세한 분석이에요."],"flow":null},"sections":[],"recentChanges":null,"notes":null}}
                """.formatted(reason == null ? "null" : "\"" + reason + "\"", ids);
    }

    protected static GitHubRelease release(String tag, Instant publishedAt) {
        return new GitHubRelease(
                tag, tag, "릴리스 노트 " + tag, "https://github.com/x/y/releases/tag/" + tag, publishedAt, false, false);
    }

    /** 그 레포에 간 AI 요청. */
    protected List<LlmRequest> requestsFor(int rank) {
        return llm.requests().stream()
                .filter(r -> r.userPrompt().contains(promptKey(rank)))
                .toList();
    }

    /** 그날 소개 행: {@code owner/name} → 행 값. 순위순. */
    protected Map<String, Map<String, Object>> introductions(long runId) {
        Map<String, Map<String, Object>> byName = new LinkedHashMap<>();
        for (Map<String, Object> row : jdbc.queryForList("""
                select r.full_name, d.run_date, i.rank, i.previous_rank, i.planned_volume, i.volume, i.final_volume,
                       i.short_reason, i.analysis_status, i.hook, i.one_liner, i.easy_explanation, i.reason,
                       i.evidence_ids, i.detail, i.detail_doc, i.input_tokens, i.output_tokens, i.cost_usd, i.analyzed_at
                from introduction i
                join repository r on r.id = i.repo_id
                join daily_run d on d.id = i.run_id
                where i.run_id = ?
                order by i.rank
                """, runId)) {
            byName.put((String) row.get("full_name"), new HashMap<>(row));
        }
        return byName;
    }

    protected Map<String, Object> introduction(long runId, int rank) {
        return introductions(runId).get(repo(rank));
    }

    /** 그날 그 레포의 상세 수집 기록. 없으면 null. */
    protected Map<String, Object> detailSnapshot(long runId, String fullName) {
        List<Map<String, Object>> rows = jdbc.queryForList("""
                select s.scope, s.success, s.failure_reason, s.readme, s.changelog, s.latest_release_tag,
                       s.readme_diff, s.changelog_added
                from repo_detail_snapshot s join repository r on r.id = s.repo_id
                where s.run_id = ? and r.full_name = ?
                """, runId, fullName);
        return rows.isEmpty() ? null : rows.getFirst();
    }

    /** 저장된 그 레포의 릴리스 태그 (발행일 최신순). */
    protected List<String> releaseTags(String fullName) {
        return jdbc.queryForList("""
                select l.tag from release l join repository r on r.id = l.repo_id
                where r.full_name = ? order by l.published_at desc
                """, String.class, fullName);
    }

    /** 보낸 AI 비용 한도 운영자 알림 수 (가짜 {@code OperatorAlertPort} 기록, BE-031). */
    protected long costLimitAlerts() {
        return operatorAlerts.ofType(AlertType.AI_COST_LIMIT).size();
    }
}
