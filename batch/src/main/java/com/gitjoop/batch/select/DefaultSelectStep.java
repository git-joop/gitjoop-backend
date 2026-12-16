package com.gitjoop.batch.select;

import com.gitjoop.batch.select.SelectionFacts.History;
import com.gitjoop.batch.select.SelectionFacts.RepoFacts;
import com.gitjoop.batch.select.SelectionFacts.TodayEntry;
import com.gitjoop.batch.select.SelectionRule.Pick;
import com.gitjoop.core.intro.EntryKind;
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
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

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
                .map(e -> new TodayEntry(Objects.requireNonNull(e.getRepo().getId()), e.getRank()))
                .toList();
        LocalDate previousDate = run.getPreviousSuccessRunDate();

        List<Long> top10Ids = todayList.stream()
                .filter(e -> SelectionRule.isTop10(e.rank()))
                .map(TodayEntry::repoId)
                .toList();
        List<RepoFacts> facts = SelectionFacts.compute(
                todayList,
                previousDate == null ? Map.of() : ranksOn(previousDate, repoById.keySet()),
                History.load(entries, introductions, top10Ids, today));
        List<Pick> picks = rule.apply(today, facts);

        Instant now = clock.instant();
        List<Introduction> rows = new ArrayList<>(picks.size());
        for (Pick pick : picks) {
            rows.add(toIntroduction(
                    run, Objects.requireNonNull(repoById.get(pick.facts().repoId())), pick, now));
        }
        introductions.saveAll(rows);
        Map<EntryKind, Long> kinds = picks.stream()
                .collect(Collectors.groupingBy(
                        Pick::entryKind, () -> new EnumMap<>(EntryKind.class), Collectors.counting()));
        log.info(
                "{} 선별 완료: 오늘 목록 {}개 중 소개 {}개 (처음 {}, 다시 돌아옴 {}, 계속 있음 {}, 직전 성공 수집 {})",
                today,
                facts.size(),
                rows.size(),
                kinds.getOrDefault(EntryKind.FIRST, 0L),
                kinds.getOrDefault(EntryKind.RETURNED, 0L),
                kinds.getOrDefault(EntryKind.STAYING, 0L),
                previousDate == null ? "없음" : previousDate);
        return Result.SELECTED;
    }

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

    private static Introduction toIntroduction(DailyRun run, Repo repo, Pick pick, Instant now) {
        RepoFacts f = pick.facts();
        Introduction intro = new Introduction(run, repo, f.rank(), pick.plannedVolume(), now);
        intro.setPreviousRank(f.previousRank());
        intro.setTop10(SelectionRule.isTop10(f.rank()));
        intro.recordEntry(pick.entryKind(), pick.streakStartDate(), pick.returnCount(), pick.lastIntroDate());
        return intro;
    }
}
