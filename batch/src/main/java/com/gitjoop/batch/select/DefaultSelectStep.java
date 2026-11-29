package com.gitjoop.batch.select;

import com.gitjoop.batch.select.SelectionFacts.PastSnapshot;
import com.gitjoop.batch.select.SelectionFacts.RepoFacts;
import com.gitjoop.batch.select.SelectionFacts.TodayEntry;
import com.gitjoop.batch.select.SelectionRule.Pick;
import com.gitjoop.core.intro.Introduction;
import com.gitjoop.core.intro.IntroductionRepository;
import com.gitjoop.core.repo.Repo;
import com.gitjoop.core.run.DailyRun;
import com.gitjoop.core.run.DailyRunRepository;
import com.gitjoop.core.trending.TrendingEntry;
import com.gitjoop.core.trending.TrendingEntryRepository;
import com.gitjoop.core.trending.TrendingSnapshot;
import com.gitjoop.core.trending.TrendingSnapshotRepository;
import jakarta.persistence.EntityManager;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 2단계 선별 (02-architecture.md §2.3, §2.6, §4.2). 사실 계산({@link SelectionFacts}) → 선별 규칙({@link SelectionRule})
 * → 소개 행 저장. 이 클래스는 누구를 어떤 분량으로 소개할지 판단하지 않고 규칙 결과를 그대로 저장한다.
 *
 * <ul>
 *   <li>과거 = {@code run_date < 오늘}인 성공 스냅샷만. 실패한 날은 비교에 쓰지 않는다 (F-015).</li>
 *   <li>과거 성공 스냅샷이 없는 첫 성공 수집한 날도 같은 흐름이다. 직전 순위는 모두 {@code null}, 연속 탑10 일수는 1.</li>
 *   <li>한 트랜잭션에서 소개 행을 모두 만든다. 그날 소개 행이 이미 있으면 아무것도 하지 않는다(재실행 멱등).</li>
 *   <li>상태 전이({@code daily_run.status})는 스케줄러(BE-012)가 결과를 보고 한다.</li>
 *   <li>{@code daily_run.previous_success_run_date}는 수집 단계(BE-002)가 채우는 칸이라 쓰지 않는다 (§2.3).</li>
 * </ul>
 */
@Service
public class DefaultSelectStep implements SelectStep {

    private static final Logger log = LoggerFactory.getLogger(DefaultSelectStep.class);

    private final DailyRunRepository runs;
    private final TrendingSnapshotRepository snapshots;
    private final TrendingEntryRepository entries;
    private final IntroductionRepository introductions;
    private final EntityManager em;
    private final Clock clock;
    private final SelectionRule rule = new SelectionRule();

    public DefaultSelectStep(DailyRunRepository runs, TrendingSnapshotRepository snapshots,
            TrendingEntryRepository entries, IntroductionRepository introductions, EntityManager em, Clock clock) {
        this.runs = runs;
        this.snapshots = snapshots;
        this.entries = entries;
        this.introductions = introductions;
        this.em = em;
        this.clock = clock;
    }

    @Override
    @Transactional
    public Result run(long runId) {
        DailyRun run = runs.findById(runId)
                .orElseThrow(() -> new IllegalStateException("daily_run이 없다: " + runId));
        TrendingSnapshot todaySnapshot = snapshots.findByRun(run)
                .filter(TrendingSnapshot::isSuccess)
                .orElseThrow(() -> new IllegalStateException(
                        "오늘 성공 스냅샷이 없어 선별할 수 없다: " + run.getRunDate()));
        LocalDate today = run.getRunDate();

        if (hasIntroductions(run)) {
            log.info("{} 소개 행이 이미 있어 선별을 건너뜀", today);
            return Result.SELECTED;
        }

        List<TrendingEntry> todayEntries = entries.findBySnapshotOrderByRankAsc(todaySnapshot);
        Map<Long, Repo> repoById = todayEntries.stream()
                .map(TrendingEntry::getRepo)
                .collect(Collectors.toMap(Repo::getId, Function.identity()));
        List<TodayEntry> todayList = todayEntries.stream()
                .map(e -> new TodayEntry(e.getRepo().getId(), e.getRank()))
                .toList();
        List<LocalDate> pastDates = successDatesBefore(today);

        List<RepoFacts> facts = SelectionFacts.compute(todayList, pastSnapshots(today, pastDates, repoById.keySet()));
        List<Pick> picks = rule.apply(facts);

        Instant now = clock.instant();
        List<Introduction> rows = new ArrayList<>(picks.size());
        for (Pick pick : picks) {
            rows.add(toIntroduction(run, repoById.get(pick.facts().repoId()), pick, now));
        }
        introductions.saveAll(rows);
        log.info("{} 선별 완료: 오늘 목록 {}개 중 소개 {}개 (직전 성공 수집 {})", today, facts.size(), rows.size(),
                pastDates.isEmpty() ? "없음" : pastDates.getFirst());
        return Result.SELECTED;
    }

    private List<LocalDate> successDatesBefore(LocalDate today) {
        return em.createQuery("""
                        select s.run.runDate from TrendingSnapshot s
                        where s.success = true and s.run.runDate < :today
                        order by s.run.runDate desc""", LocalDate.class)
                .setParameter("today", today)
                .getResultList();
    }

    private boolean hasIntroductions(DailyRun run) {
        return em.createQuery("select count(i) from Introduction i where i.run = :run", Long.class)
                .setParameter("run", run)
                .getSingleResult() > 0;
    }

    /** 과거 성공 스냅샷(날짜 내림차순). 순위는 오늘 목록에 있는 레포만 읽는다. */
    private List<PastSnapshot> pastSnapshots(LocalDate today, List<LocalDate> pastDates, Set<Long> repoIds) {
        Map<LocalDate, Map<Long, Integer>> ranksByDate = new LinkedHashMap<>();
        pastDates.forEach(d -> ranksByDate.put(d, new HashMap<>()));
        if (!repoIds.isEmpty()) {
            List<Object[]> rows = em.createQuery("""
                            select s.run.runDate, e.repo.id, e.rank from TrendingEntry e join e.snapshot s
                            where s.success = true and s.run.runDate < :today and e.repo.id in :repoIds""",
                            Object[].class)
                    .setParameter("today", today)
                    .setParameter("repoIds", repoIds)
                    .getResultList();
            for (Object[] row : rows) {
                ranksByDate.get((LocalDate) row[0]).put((Long) row[1], (Integer) row[2]);
            }
        }
        return ranksByDate.entrySet().stream()
                .map(e -> new PastSnapshot(e.getKey(), Map.copyOf(e.getValue())))
                .toList();
    }

    /**
     * 규칙 결과를 소개 행으로. 유형·재등장 칸({@code is_new_entry}, {@code is_reentry}, {@code already_introduced},
     * {@code prev_appearance_start/end}, {@code prev_best_rank})은 BE-016이 지울 때까지 기본값({@code false}/{@code null})이다.
     */
    private static Introduction toIntroduction(DailyRun run, Repo repo, Pick pick, Instant now) {
        RepoFacts f = pick.facts();
        Introduction intro = new Introduction(run, repo, f.rank(), pick.plannedVolume(), now);
        intro.setPreviousRank(f.previousRank());
        intro.setTop10(SelectionRule.isTop10(f.rank()));
        intro.setTop10StreakDays(f.top10StreakDays());
        return intro;
    }
}
