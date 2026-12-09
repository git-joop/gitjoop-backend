package com.gitjoop.batch.select;

import com.gitjoop.batch.select.SelectionFacts.RepoFacts;
import com.gitjoop.core.intro.IntroVolume;
import java.util.Comparator;
import java.util.List;

final class SelectionRule {

    static final int TOP10_MAX_RANK = 10;

    record Pick(RepoFacts facts, IntroVolume plannedVolume) {}

    static boolean isTop10(int rank) {
        return rank >= 1 && rank <= TOP10_MAX_RANK;
    }

    List<Pick> apply(List<RepoFacts> facts) {
        return facts.stream()
                .filter(f -> isTop10(f.rank()))
                .sorted(Comparator.comparingInt(RepoFacts::rank))
                .map(f -> new Pick(f, IntroVolume.FULL))
                .toList();
    }
}
