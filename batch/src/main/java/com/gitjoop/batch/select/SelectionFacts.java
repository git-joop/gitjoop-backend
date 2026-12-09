package com.gitjoop.batch.select;

import java.util.Comparator;
import java.util.List;
import java.util.Map;

final class SelectionFacts {

    private SelectionFacts() {}

    record TodayEntry(long repoId, int rank) {}

    record RepoFacts(long repoId, int rank, Integer previousRank) {}

    static List<RepoFacts> compute(List<TodayEntry> today, Map<Long, Integer> previousRanks) {
        return today.stream()
                .sorted(Comparator.comparingInt(TodayEntry::rank))
                .map(e -> new RepoFacts(e.repoId(), e.rank(), previousRanks.get(e.repoId())))
                .toList();
    }
}
