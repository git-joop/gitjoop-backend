package com.gitjoop.batch.analyze;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

/**
 * 레포 1개의 AI 입력 (planning/03 §4.4). 소개 유형 구분 없이 모든 레포가 같은 항목을 받는다.
 *
 * @param previousRank       직전 성공 수집의 순위. 첫 성공 수집한 날이거나 직전 목록에 없으면 null (순위 변화 없음)
 * @param hasPreviousDetail  직전 상세 수집 기록이 있는가. 있을 때만 README 바뀐 부분·CHANGELOG 추가분을 넣는다
 * @param readmeDiff         README 바뀐 부분 (repo_detail_snapshot.readme_diff). 없으면 null
 * @param changelogAdded     CHANGELOG 추가분 (repo_detail_snapshot.changelog_added). 없으면 null
 * @param releases           AI에 넘길 릴리스 ({@code DetailHistory#releasesToPass}, 최신순)
 */
public record AnalysisInput(
        String fullName,
        LocalDate runDate,
        int rank,
        Integer previousRank,
        String description,
        String language,
        Integer todayStars,
        Integer totalStars,
        Instant githubCreatedAt,
        String readme,
        boolean hasPreviousDetail,
        String readmeDiff,
        String changelogAdded,
        List<ReleaseNote> releases) {

    public AnalysisInput {
        releases = List.copyOf(releases);
    }

    public record ReleaseNote(String tag, String name, Instant publishedAt, String body) {}
}
