package com.gitjoop.batch.select;

import com.gitjoop.core.intro.IntroductionRepository;
import com.gitjoop.core.intro.LastIntroDate;
import com.gitjoop.core.trending.RankedDay;
import com.gitjoop.core.trending.TrendingEntryRepository;
import java.time.LocalDate;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;
import java.util.stream.Collectors;
import org.jspecify.annotations.Nullable;

final class SelectionFacts {

    private SelectionFacts() {}

    record TodayEntry(long repoId, int rank) {}

    record RepoFacts(
            long repoId,
            int rank,
            @Nullable Integer previousRank,
            List<LocalDate> top10Days,
            @Nullable LocalDate lastIntroDate) {

        RepoFacts {
            top10Days = List.copyOf(top10Days);
        }
    }

    record History(Map<Long, List<LocalDate>> top10Days, Map<Long, LocalDate> lastIntroDates) {

        static final History EMPTY = new History(Map.of(), Map.of());

        static History load(
                TrendingEntryRepository entries,
                IntroductionRepository introductions,
                Collection<Long> repoIds,
                LocalDate today) {
            if (repoIds.isEmpty()) {
                return EMPTY;
            }
            Map<Long, TreeSet<LocalDate>> days = new HashMap<>();
            for (RankedDay day : entries.findRankedDaysBefore(repoIds, today, SelectionRule.TOP10_MAX_RANK)) {
                days.computeIfAbsent(day.repoId(), id -> new TreeSet<>()).add(day.runDate());
            }
            Map<Long, List<LocalDate>> top10Days = days.entrySet().stream()
                    .collect(Collectors.toMap(Map.Entry::getKey, e -> List.copyOf(e.getValue())));
            Map<Long, LocalDate> lastIntroDates = introductions.findLastPublicIntroDates(repoIds, today).stream()
                    .collect(Collectors.toMap(LastIntroDate::repoId, LastIntroDate::runDate));
            return new History(top10Days, lastIntroDates);
        }
    }

    static List<RepoFacts> compute(List<TodayEntry> today, Map<Long, Integer> previousRanks, History history) {
        return today.stream()
                .sorted(Comparator.comparingInt(TodayEntry::rank))
                .map(e -> new RepoFacts(
                        e.repoId(),
                        e.rank(),
                        previousRanks.get(e.repoId()),
                        history.top10Days().getOrDefault(e.repoId(), List.of()),
                        history.lastIntroDates().get(e.repoId())))
                .toList();
    }
}
