package com.gitjoop.batch.select;

import com.gitjoop.batch.select.SelectionFacts.RepoFacts;
import com.gitjoop.core.intro.EntryKind;
import com.gitjoop.core.intro.IntroVolume;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import org.jspecify.annotations.Nullable;

final class SelectionRule {

    static final int TOP10_MAX_RANK = 10;
    static final int RETURN_GAP_DAYS = 7;

    record Pick(
            RepoFacts facts,
            EntryKind entryKind,
            IntroVolume plannedVolume,
            LocalDate streakStartDate,
            @Nullable Integer returnCount,
            @Nullable LocalDate lastIntroDate) {}

    static boolean isTop10(int rank) {
        return rank >= 1 && rank <= TOP10_MAX_RANK;
    }

    List<Pick> apply(LocalDate today, List<RepoFacts> facts) {
        return facts.stream()
                .filter(f -> isTop10(f.rank()))
                .sorted(Comparator.comparingInt(RepoFacts::rank))
                .map(f -> pick(today, f))
                .toList();
    }

    private static Pick pick(LocalDate today, RepoFacts f) {
        List<LocalDate> days = f.top10Days().stream().sorted().toList();
        if (days.isEmpty()) {
            return new Pick(f, EntryKind.FIRST, IntroVolume.FULL, today, null, null);
        }
        if (isGap(days.getLast(), today)) {
            LocalDate lastIntro = f.lastIntroDate();
            IntroVolume volume = lastIntro == null ? IntroVolume.FULL : IntroVolume.RETURN;
            return new Pick(f, EntryKind.RETURNED, volume, today, returnCount(days, today), lastIntro);
        }
        return new Pick(f, EntryKind.STAYING, IntroVolume.LINE, streakStart(days, today), null, null);
    }

    private static boolean isGap(LocalDate earlier, LocalDate later) {
        return ChronoUnit.DAYS.between(earlier, later) >= RETURN_GAP_DAYS;
    }

    private static LocalDate streakStart(List<LocalDate> days, LocalDate today) {
        LocalDate start = today;
        for (LocalDate day : days.reversed()) {
            if (isGap(day, start)) {
                break;
            }
            start = day;
        }
        return start;
    }

    private static int returnCount(List<LocalDate> days, LocalDate today) {
        List<LocalDate> all = new ArrayList<>(days);
        all.add(today);
        int count = 0;
        for (int i = 1; i < all.size(); i++) {
            if (isGap(all.get(i - 1), all.get(i))) {
                count++;
            }
        }
        return count;
    }
}
