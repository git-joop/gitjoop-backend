package com.gitjoop.batch.select;

import com.gitjoop.batch.select.SelectionCalculator.PastSnapshot;
import com.gitjoop.batch.select.SelectionCalculator.Selection;
import com.gitjoop.batch.select.SelectionCalculator.TodayEntry;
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
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 2단계 선별 (02-architecture.md §2.3, §4.2). 오늘 성공 스냅샷을 직전·과거 성공 스냅샷과 비교해 소개 행을 만든다.
 *
 * <ul>
 *   <li>과거 = {@code run_date < 오늘}인 성공 스냅샷만. 실패한 날은 비교에 쓰지 않는다 (F-015).</li>
 *   <li>과거 성공 스냅샷이 없으면 서비스의 첫 성공 수집이므로 {@link Result#BASELINE} (F-017).</li>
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
    private final SelectionCalculator calculator;

    @Autowired
    public DefaultSelectStep(DailyRunRepository runs, TrendingSnapshotRepository snapshots,
            TrendingEntryRepository entries, IntroductionRepository introductions, EntityManager em, Clock clock) {
        this(runs, snapshots, entries, introductions, em, clock, new SelectionCalculator());
    }

    /** 테스트용: 탑 범위를 넓힌 계산기로 상한(CAP_EXCEEDED) 저장 경로를 확인한다. */
    DefaultSelectStep(DailyRunRepository runs, TrendingSnapshotRepository snapshots,
            TrendingEntryRepository entries, IntroductionRepository introductions, EntityManager em, Clock clock,
            SelectionCalculator calculator) {
        this.runs = runs;
        this.snapshots = snapshots;
        this.entries = entries;
        this.introductions = introductions;
        this.em = em;
        this.clock = clock;
        this.calculator = calculator;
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

        List<LocalDate> pastDates = successDatesBefore(today);
        if (pastDates.isEmpty()) {
            log.info("{} 첫 성공 수집: 기준선, 소개 행 없음", today);
            return Result.BASELINE;
        }

        if (hasIntroductions(run)) {
            log.info("{} 소개 행이 이미 있어 선별을 건너뜀", today);
            return Result.SELECTED;
        }

        List<TrendingEntry> todayEntries = entries.findBySnapshotOrderByRankAsc(todaySnapshot);
        Map<Long, Repo> repoById = todayEntries.stream()
                .map(TrendingEntry::getRepo)
                .collect(Collectors.toMap(Repo::getId, Function.identity()));
        List<TodayEntry> todayList = todayEntries.stream()
                .map(e -> new TodayEntry(e.getRepo().getId(), e.getRank(), e.getRepo().getLastFullIntroDate()))
                .toList();

        List<Selection> selections = calculator.select(todayList, pastSnapshots(today, pastDates, repoById.keySet()));

        Instant now = clock.instant();
        List<Introduction> rows = new ArrayList<>(selections.size());
        for (Selection s : selections) {
            rows.add(toIntroduction(run, repoById.get(s.repoId()), s, now));
        }
        introductions.saveAll(rows);
        log.info("{} 선별 완료: 소개 {}개 (직전 성공 수집 {})", today, rows.size(), pastDates.getFirst());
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

    private static Introduction toIntroduction(DailyRun run, Repo repo, Selection s, Instant now) {
        Introduction intro = new Introduction(run, repo, s.rank(), s.plannedVolume(), now);
        intro.setPreviousRank(s.previousRank());
        intro.setTop10(s.top10());
        intro.setNewEntry(s.newEntry());
        intro.setReentry(s.reentry());
        intro.setTop10StreakDays(s.top10StreakDays());
        intro.setAlreadyIntroduced(s.alreadyIntroduced());
        intro.setPrevAppearanceStart(s.prevAppearanceStart());
        intro.setPrevAppearanceEnd(s.prevAppearanceEnd());
        intro.setPrevBestRank(s.prevBestRank());
        intro.setShortReason(s.shortReason());
        return intro;
    }
}
