package com.gitjoop.batch.detail;

import com.gitjoop.core.repo.Release;
import com.gitjoop.core.repo.ReleaseRepository;
import com.gitjoop.core.repo.Repo;
import com.gitjoop.core.repo.RepoDetailSnapshot;
import com.gitjoop.core.repo.RepoDetailSnapshotRepository;
import com.gitjoop.core.run.DailyRun;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Limit;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * 상세 수집 기록 조회 (02-architecture.md §2.4, §4.1). 조회는 core 리포지토리 메서드가 하고 이 클래스는 조립만 한다
 * (02-architecture.md §3 조회의 자리).
 *
 * <p><b>직전 상세 수집</b> = 그 레포의 성공한 상세 수집 중 {@code run_date < 오늘}인 최신 행. 오늘 기록과는 비교하지 않는다.
 * 실패한 수집(README 없음 포함)은 비교 기준에서 뺀다.
 *
 * <p>AI 분석(BE-005)은 {@link #releasesToPass}로 그 레포에 넘길 릴리스를 얻는다.
 */
@Component
public class DetailHistory {

    /** 직전 상세 수집 기록이 없을 때 넘기는 최근 정식 릴리스 수 (F-022). */
    public static final int FIRST_RELEASE_COUNT = 3;

    private final RepoDetailSnapshotRepository snapshots;
    private final ReleaseRepository releases;

    public DetailHistory(RepoDetailSnapshotRepository snapshots, ReleaseRepository releases) {
        this.snapshots = snapshots;
        this.releases = releases;
    }

    /** 직전 상세 수집 (범위 상관없음). 새 릴리스 판단 기준. */
    @Transactional(readOnly = true)
    public Optional<RepoDetailSnapshot> previous(Repo repo, LocalDate runDate) {
        return previous(repo.getId(), runDate);
    }

    Optional<RepoDetailSnapshot> previous(long repoId, LocalDate runDate) {
        return snapshots.findLatestSuccessBefore(repoId, runDate);
    }

    /**
     * README·CHANGELOG 비교 기준: README가 있는 직전 성공 상세 수집. 지금은 상세 수집 범위가 항상
     * {@link com.gitjoop.core.repo.DetailScope#FULL}이고 README가 없으면 실패로 기록하므로, 성공 기록에는 README가 있다.
     * 예전 규칙의 {@link com.gitjoop.core.repo.DetailScope#RELEASES_ONLY} 기록처럼 README 없이 성공한 행이 남아 있으면
     * 그 행은 건너뛰고 더 이전의 README 있는 기록과 비교한다.
     */
    Optional<RepoDetailSnapshot> previousWithReadme(long repoId, LocalDate runDate) {
        return snapshots.findLatestSuccessWithReadmeBefore(repoId, runDate);
    }

    /** 그날 그 레포의 상세 수집. */
    @Transactional(readOnly = true)
    public Optional<RepoDetailSnapshot> of(Repo repo, DailyRun run) {
        return snapshots.findByRepoAndRun(repo, run);
    }

    /**
     * 그날 AI에 넘길 릴리스 (최신순, F-022). 그날 상세 수집이 성공했을 때만 있다.
     * <ul>
     *   <li>직전 상세 수집이 있으면: 직전 상세 수집 시각 이후 ~ 그날 상세 수집 시각까지 발행된 정식 릴리스(새 릴리스).
     *   <li>없으면: 그날 상세 수집 시각까지 발행된 최근 정식 릴리스 {@value #FIRST_RELEASE_COUNT}개.
     * </ul>
     */
    @Transactional(readOnly = true)
    public List<Release> releasesToPass(Repo repo, DailyRun run) {
        Optional<RepoDetailSnapshot> today = of(repo, run).filter(RepoDetailSnapshot::isSuccess);
        if (today.isEmpty()) {
            return List.of();
        }
        Instant until = today.get().getFetchedAt();
        return previous(repo, run.getRunDate())
                .map(previous -> releases.findPublishedBetween(repo, previous.getFetchedAt(), until))
                .orElseGet(() -> releases.findPublishedUntil(repo, until, Limit.of(FIRST_RELEASE_COUNT)));
    }
}
