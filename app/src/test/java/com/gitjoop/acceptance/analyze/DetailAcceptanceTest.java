package com.gitjoop.acceptance.analyze;

import static org.assertj.core.api.Assertions.assertThat;

import com.gitjoop.acceptance.support.FakeGitHubClient.RepoResponse;
import com.gitjoop.batch.detail.GitHubRelease;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * TE-005: 상세 수집(F-021), 변화 계산(F-022), 상세 수집 실패의 짧은 소개(F-024 중 README 부분).
 * AI 입력에 들어가는지는 {@link AnalysisInputAcceptanceTest}가 본다.
 */
class DetailAcceptanceTest extends DetailAnalyzeAcceptanceTest {

    private static final Instant BEFORE_D1 = Instant.parse("2026-11-20T00:00:00Z");

    // ── F-021 ────────────────────────────────────────────────

    @Test
    void F021_소개_대상은_기본_정보_README_CHANGELOG_릴리스를_받고_README_CHANGELOG_원문과_최신_릴리스_태그를_저장한다() {
        givenRepo(
                repo(1),
                RepoResponse.of(repo(1))
                        .withReadme("# repo1\n\n첫 README")
                        .withChangelog("# Changelog\n\n## 1.0.0\n- 첫 버전\n")
                        .withCreatedAt(Instant.parse("2026-11-18T03:00:00Z"))
                        .withReleases(List.of(release("v1.0.0", BEFORE_D1))));
        long runId = collectAndSelect(D1);

        detailStep.run(runId);

        // 탑10 레포 10개 모두 4가지를 받는다
        for (int rank = 1; rank <= 10; rank++) {
            String name = repo(rank);
            assertThat(github.calls())
                    .filteredOn(c -> c.fullName().equals(name))
                    .extracting(c -> c.method())
                    .contains("fetchRepo", "fetchReadme", "fetchChangelog", "fetchReleases");
        }
        assertThat(github.calls()).noneMatch(c -> c.fullName().equals(repo(11)));
        Map<String, Object> snapshot = detailSnapshot(runId, repo(1));
        assertThat(snapshot)
                .containsEntry("success", true)
                .containsEntry("scope", "FULL")
                .containsEntry("readme", "# repo1\n\n첫 README")
                .containsEntry("changelog", "# Changelog\n\n## 1.0.0\n- 첫 버전\n")
                .containsEntry("latest_release_tag", "v1.0.0");
        assertThat(jdbc.queryForObject(
                                "select github_created_at from repository where full_name = ?",
                                Timestamp.class,
                                repo(1))
                        .toInstant())
                .isEqualTo(Instant.parse("2026-11-18T03:00:00Z"));
    }

    @Test
    void F021_전날_상세_수집한_레포도_오늘_README_CHANGELOG_릴리스를_다시_받는다() {
        long d1 = collectAndSelect(D1);
        detailStep.run(d1);
        github.reset(); // 부른 기록만 비우고 응답은 다시 정한다
        for (int rank = 1; rank <= 10; rank++) {
            givenRepo(repo(rank), RepoResponse.of(repo(rank)));
        }

        long d2 = collectAndSelect(D2);
        detailStep.run(d2);

        for (int rank = 1; rank <= 10; rank++) {
            String name = repo(rank);
            assertThat(github.calls())
                    .filteredOn(c -> c.fullName().equals(name))
                    .extracting(c -> c.method())
                    .contains("fetchRepo", "fetchReadme", "fetchChangelog", "fetchReleases");
            assertThat(detailSnapshot(d2, repo(rank)))
                    .containsEntry("scope", "FULL")
                    .containsEntry("success", true);
        }
        assertThat(introductions(d2).values()).allSatisfy(r -> {
            assertThat(r.get("volume")).isEqualTo("LINE");
            assertThat(r.get("analysis_status")).isEqualTo("NOT_REQUIRED");
        });
    }

    @Test
    void F021_CHANGELOG가_없는_것은_정상이고_소개는_전체_소개로_남는다() {
        long runId = collectAndSelect(D1); // 기본 응답: CHANGELOG 없음

        detailStep.run(runId);

        assertThat(detailSnapshot(runId, repo(1)))
                .containsEntry("success", true)
                .containsEntry("changelog", null);
        assertThat(introduction(runId, 1))
                .containsEntry("volume", "FULL")
                .containsEntry("short_reason", null)
                .containsEntry("analysis_status", "PENDING");
    }

    @Test
    void F021_draft와_pre_release는_릴리스에서_빠진다() {
        givenRepo(
                repo(1),
                RepoResponse.of(repo(1))
                        .withReleases(List.of(
                                release("v1.0.0", Instant.parse("2026-11-01T00:00:00Z")),
                                new GitHubRelease(
                                        "v2.0.0-rc1",
                                        "rc",
                                        "rc",
                                        null,
                                        Instant.parse("2026-11-10T00:00:00Z"),
                                        false,
                                        true),
                                new GitHubRelease("v3.0.0", "draft", "draft", null, null, true, false))));
        long runId = collectAndSelect(D1);

        detailStep.run(runId);

        assertThat(releaseTags(repo(1))).containsExactly("v1.0.0");
        assertThat(detailSnapshot(runId, repo(1))).containsEntry("latest_release_tag", "v1.0.0");
    }

    @Test
    void F021_같은_날_다시_돌려도_GitHub를_다시_부르지_않는다() {
        long runId = collectAndSelect(D1);
        detailStep.run(runId);
        int calls = github.calls().size();

        detailStep.run(runId);

        assertThat(github.calls()).hasSize(calls);
        assertThat(jdbc.queryForObject(
                        "select count(*) from repo_detail_snapshot where run_id = ?", Integer.class, runId))
                .isEqualTo(10);
    }

    // ── F-022 ────────────────────────────────────────────────

    @Test
    void F022_직전_상세_수집_기록이_없으면_최근_정식_릴리스_3개를_저장하고_변화는_없다() {
        givenRepo(
                repo(1),
                RepoResponse.of(repo(1))
                        .withChangelog("# Changelog\n")
                        .withReleases(List.of(
                                release("v1.0.0", Instant.parse("2026-11-01T00:00:00Z")),
                                release("v1.1.0", Instant.parse("2026-11-05T00:00:00Z")),
                                release("v1.2.0", Instant.parse("2026-11-10T00:00:00Z")),
                                release("v1.3.0", Instant.parse("2026-11-15T00:00:00Z")))));
        long runId = collectAndSelect(D1);

        detailStep.run(runId);

        assertThat(releaseTags(repo(1))).containsExactly("v1.3.0", "v1.2.0", "v1.1.0");
        assertThat(detailSnapshot(runId, repo(1)))
                .containsEntry("readme_diff", null)
                .containsEntry("changelog_added", null);
    }

    @Test
    void F022_직전_상세_수집_기록이_있으면_README_바뀐_부분_CHANGELOG_추가분_새_릴리스를_계산한다() {
        givenRepo(
                repo(1),
                RepoResponse.of(repo(1))
                        .withReadme("# repo1\n\n설치 방법\n")
                        .withChangelog("# Changelog\n\n## 1.0.0\n- 첫 버전\n")
                        .withReleases(List.of(release("v1.0.0", BEFORE_D1))));
        long d1 = collectAndSelect(D1);
        detailStep.run(d1);

        givenRepo(
                repo(1),
                RepoResponse.of(repo(1))
                        .withReadme("# repo1\n\n설치 방법\n\n브라우저 확장 지원\n")
                        .withChangelog("# Changelog\n\n## 2.0.0\n- 브라우저 확장\n\n## 1.0.0\n- 첫 버전\n")
                        .withReleases(List.of(
                                release("v2.0.0", Instant.parse("2026-11-24T12:00:00Z")), // D1 05:00 KST 이후
                                release("v1.0.0", BEFORE_D1))));
        long d2 = collectAndSelect(D2);
        detailStep.run(d2);

        Map<String, Object> snapshot = detailSnapshot(d2, repo(1));
        assertThat((String) snapshot.get("readme_diff")).contains("+브라우저 확장 지원");
        assertThat((String) snapshot.get("changelog_added"))
                .contains("## 2.0.0")
                .contains("- 브라우저 확장")
                .doesNotContain("첫 버전");
        assertThat(snapshot).containsEntry("latest_release_tag", "v2.0.0");
        assertThat(releaseTags(repo(1))).containsExactly("v2.0.0", "v1.0.0");
        // README가 바뀌지 않은 레포는 바뀐 부분이 없다
        assertThat(detailSnapshot(d2, repo(2))).containsEntry("readme_diff", null);
    }

    @Test
    void F022_오늘_다시_실행해도_오늘_기록과_비교하지_않는다() {
        givenRepo(repo(1), RepoResponse.of(repo(1)).withReadme("# repo1\n\n어제\n"));
        long d1 = collectAndSelect(D1);
        detailStep.run(d1);
        givenRepo(repo(1), RepoResponse.of(repo(1)).withReadme("# repo1\n\n오늘\n"));
        long d2 = collectAndSelect(D2);
        detailStep.run(d2);

        detailStep.run(d2);

        assertThat((String) detailSnapshot(d2, repo(1)).get("readme_diff"))
                .contains("-어제")
                .contains("+오늘");
    }

    // ── F-024 (상세 수집 실패) ─────────────────────────────────

    @Test
    void F024_README를_받지_못한_레포는_짧은_소개로_저장되고_AI를_부르지_않는다() {
        givenRepo(repo(3), RepoResponse.of(repo(3)).withReadme(null));
        long runId = collectAndSelect(D1);
        respondWithValidJson();

        detailStep.run(runId);
        analyzeStep.run(runId);

        assertThat(introduction(runId, 3))
                .containsEntry("volume", "SHORT")
                .containsEntry("short_reason", "DETAIL_FAILED")
                .containsEntry("hook", null);
        assertThat(detailSnapshot(runId, repo(3))).containsEntry("success", false);
        assertThat(requestsFor(3)).isEmpty();
        assertThat(introduction(runId, 2)).containsEntry("volume", "FULL").containsEntry("analysis_status", "DONE");
    }

    @Test
    void F024_GitHub_오류인_레포는_짧은_소개로_저장되고_다시_요청하지_않는다() {
        long runId = collectAndSelect(D1);
        github.givenFailure(repo(5));
        respondWithValidJson();

        detailStep.run(runId);
        long githubCalls = github.callsFor(repo(5));
        detailStep.run(runId);
        analyzeStep.run(runId);

        assertThat(github.callsFor(repo(5))).as("재실행해도 GitHub를 다시 부르지 않음").isEqualTo(githubCalls);
        assertThat(introduction(runId, 5))
                .containsEntry("volume", "SHORT")
                .containsEntry("short_reason", "DETAIL_FAILED");
        assertThat(requestsFor(5)).isEmpty();
    }
}
