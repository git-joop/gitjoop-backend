package com.gitjoop.batch.detail;

import com.gitjoop.core.repo.Release;
import com.gitjoop.core.repo.Repo;
import com.gitjoop.core.repo.RepoDetailSnapshot;
import com.gitjoop.core.run.DailyRun;
import jakarta.persistence.EntityManager;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * 상세 수집 기록 조회 (02-architecture.md §2.4, §4.1).
 *
 * <p><b>직전 상세 수집</b> = 그 레포의 성공한 상세 수집 중 {@code run_date < 오늘}인 최신 행. 오늘 기록과는 비교하지 않는다.
 * 실패한 수집(README 없음 포함)은 비교 기준에서 뺀다.
 *
 * <p>AI 분석(BE-005)은 {@link #releasesToPass}로 그 레포에 넘길 릴리스를 얻는다.
 */
@Component
@Transactional(readOnly = true)
public class DetailHistory {

    /** 직전 상세 수집 기록이 없을 때 넘기는 최근 정식 릴리스 수 (F-022). */
    public static final int FIRST_RELEASE_COUNT = 3;

    private final EntityManager em;

    public DetailHistory(EntityManager em) {
        this.em = em;
    }

    /** 직전 상세 수집 (범위 상관없음). 새 릴리스 판단 기준. */
    public Optional<RepoDetailSnapshot> previous(Repo repo, LocalDate runDate) {
        return previous(repo.getId(), runDate);
    }

    Optional<RepoDetailSnapshot> previous(long repoId, LocalDate runDate) {
        return em.createQuery("""
                        select s from RepoDetailSnapshot s join fetch s.run r
                        where s.repo.id = :repoId and s.success = true and r.runDate < :runDate
                        order by r.runDate desc""", RepoDetailSnapshot.class)
                .setParameter("repoId", repoId)
                .setParameter("runDate", runDate)
                .setMaxResults(1)
                .getResultStream()
                .findFirst();
    }

    /**
     * README·CHANGELOG 비교 기준: README를 받은 직전 상세 수집. 릴리스만 확인한 날(짧은 소개)은 README가 없으므로 건너뛴다.
     */
    Optional<RepoDetailSnapshot> previousWithReadme(long repoId, LocalDate runDate) {
        return em.createQuery("""
                        select s from RepoDetailSnapshot s join fetch s.run r
                        where s.repo.id = :repoId and s.success = true and s.readme is not null
                          and r.runDate < :runDate
                        order by r.runDate desc""", RepoDetailSnapshot.class)
                .setParameter("repoId", repoId)
                .setParameter("runDate", runDate)
                .setMaxResults(1)
                .getResultStream()
                .findFirst();
    }

    /** 그날 그 레포의 상세 수집. */
    public Optional<RepoDetailSnapshot> of(Repo repo, DailyRun run) {
        return em.createQuery("""
                        select s from RepoDetailSnapshot s where s.repo = :repo and s.run = :run""",
                        RepoDetailSnapshot.class)
                .setParameter("repo", repo)
                .setParameter("run", run)
                .getResultStream()
                .findFirst();
    }

    /**
     * 그날 AI에 넘길 릴리스 (최신순, F-022). 그날 상세 수집이 성공했을 때만 있다.
     * <ul>
     *   <li>직전 상세 수집이 있으면: 직전 상세 수집 시각 이후 ~ 그날 상세 수집 시각까지 발행된 정식 릴리스(새 릴리스).
     *   <li>없으면: 그날 상세 수집 시각까지 발행된 최근 정식 릴리스 {@value #FIRST_RELEASE_COUNT}개.
     * </ul>
     */
    public List<Release> releasesToPass(Repo repo, DailyRun run) {
        Optional<RepoDetailSnapshot> today = of(repo, run).filter(RepoDetailSnapshot::isSuccess);
        if (today.isEmpty()) {
            return List.of();
        }
        Instant until = today.get().getFetchedAt();
        Optional<RepoDetailSnapshot> previous = previous(repo, run.getRunDate());
        if (previous.isPresent()) {
            return em.createQuery("""
                            select r from Release r where r.repo = :repo
                              and r.publishedAt > :since and r.publishedAt <= :until
                            order by r.publishedAt desc""", Release.class)
                    .setParameter("repo", repo)
                    .setParameter("since", previous.get().getFetchedAt())
                    .setParameter("until", until)
                    .getResultList();
        }
        return em.createQuery("""
                        select r from Release r where r.repo = :repo and r.publishedAt <= :until
                        order by r.publishedAt desc""", Release.class)
                .setParameter("repo", repo)
                .setParameter("until", until)
                .setMaxResults(FIRST_RELEASE_COUNT)
                .getResultList();
    }
}
