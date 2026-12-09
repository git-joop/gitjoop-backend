package com.gitjoop.batch.select;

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
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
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
 *   <li>직전 순위는 {@code daily_run.previous_success_run_date}(수집 단계가 채운 직전 성공 스냅샷 날짜)의 성공 스냅샷에서
 *       읽는다. 그 날짜를 다시 계산하지 않는다(§2.3 "다른 단계는 읽기만", §3 조회의 자리). 실패한 날은 그 칸에 들어가지
 *       않으므로 비교에 쓰이지 않는다 (F-015).</li>
 *   <li>그 칸이 {@code null}이면(과거 성공 스냅샷이 없는 첫 성공 수집한 날 등) 같은 흐름이고 직전 순위는 모두 {@code null}.</li>
 *   <li>연속 탑10 일수는 계산하지 않는다(필요하면 Trending 기록으로 다시 계산, §2.6).</li>
 *   <li>한 트랜잭션에서 소개 행을 모두 만든다. 그날 소개 행이 이미 있으면 아무것도 하지 않는다(재실행 멱등).</li>
 *   <li>상태 전이({@code daily_run.status})는 스케줄러(BE-012)가 결과를 보고 한다.</li>
 *   <li>{@code daily_run.previous_success_run_date}는 수집 단계(BE-002)가 채우는 칸이라 읽기만 한다 (§2.3).</li>
 * </ul>
 */
@Service
public class DefaultSelectStep implements SelectStep {

    private static final Logger log = LoggerFactory.getLogger(DefaultSelectStep.class);

    private final DailyRunRepository runs;
    private final TrendingSnapshotRepository snapshots;
    private final TrendingEntryRepository entries;
    private final IntroductionRepository introductions;
    private final Clock clock;
    private final SelectionRule rule = new SelectionRule();

    public DefaultSelectStep(
            DailyRunRepository runs,
            TrendingSnapshotRepository snapshots,
            TrendingEntryRepository entries,
            IntroductionRepository introductions,
            Clock clock) {
        this.runs = runs;
        this.snapshots = snapshots;
        this.entries = entries;
        this.introductions = introductions;
        this.clock = clock;
    }

    @Override
    @Transactional
    public Result run(long runId) {
        DailyRun run = runs.findById(runId).orElseThrow(() -> new IllegalStateException("daily_run이 없다: " + runId));
        TrendingSnapshot todaySnapshot = snapshots
                .findByRun(run)
                .filter(TrendingSnapshot::isSuccess)
                .orElseThrow(() -> new IllegalStateException("오늘 성공 스냅샷이 없어 선별할 수 없다: " + run.getRunDate()));
        LocalDate today = run.getRunDate();

        if (introductions.existsByRun(run)) {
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
        LocalDate previousDate = run.getPreviousSuccessRunDate();

        List<RepoFacts> facts = SelectionFacts.compute(
                todayList, previousDate == null ? Map.of() : ranksOn(previousDate, repoById.keySet()));
        List<Pick> picks = rule.apply(facts);

        Instant now = clock.instant();
        List<Introduction> rows = new ArrayList<>(picks.size());
        for (Pick pick : picks) {
            rows.add(toIntroduction(run, repoById.get(pick.facts().repoId()), pick, now));
        }
        introductions.saveAll(rows);
        log.info(
                "{} 선별 완료: 오늘 목록 {}개 중 소개 {}개 (직전 성공 수집 {})",
                today,
                facts.size(),
                rows.size(),
                previousDate == null ? "없음" : previousDate);
        return Result.SELECTED;
    }

    /**
     * 그날 성공 스냅샷의 레포 ID → 순위. 오늘 목록에 있는 레포만 남긴다. 그날 행이나 성공 스냅샷이 없으면 빈 맵
     * (직전 순위 모두 {@code null}).
     */
    private Map<Long, Integer> ranksOn(LocalDate date, Set<Long> repoIds) {
        Map<Long, Integer> ranks = new HashMap<>();
        runs
                .findByRunDate(date)
                .flatMap(snapshots::findByRun)
                .filter(TrendingSnapshot::isSuccess)
                .map(entries::findBySnapshotOrderByRankAsc)
                .orElse(List.of())
                .stream()
                .filter(e -> repoIds.contains(e.getRepo().getId()))
                .forEach(e -> ranks.put(e.getRepo().getId(), e.getRank()));
        return ranks;
    }

    /** 규칙 결과를 소개 행으로. */
    private static Introduction toIntroduction(DailyRun run, Repo repo, Pick pick, Instant now) {
        RepoFacts f = pick.facts();
        Introduction intro = new Introduction(run, repo, f.rank(), pick.plannedVolume(), now);
        intro.setPreviousRank(f.previousRank());
        intro.setTop10(SelectionRule.isTop10(f.rank()));
        return intro;
    }
}
