package com.gitjoop.batch.select;

import com.gitjoop.core.intro.IntroVolume;
import com.gitjoop.core.intro.ShortReason;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * 선별 판정 (planning/03 §3, 02-architecture.md §4.2). DB 없이 값만으로 계산한다.
 *
 * <p>입력의 "과거"는 오늘보다 이전 날짜의 <b>성공한</b> 수집뿐이다. 실패한 날은 호출하는 쪽이 빼고 넘기므로,
 * 여기서는 실패한 날이 아예 없는 것처럼 계산된다 (직전 수집 = 마지막 성공 수집, 실패한 날은 "빠진 날"로 세지 않음).
 */
final class SelectionCalculator {

    /** 1~10위가 탑10이다 (F-018). */
    static final int TOP10_MAX_RANK = 10;

    /** 새 레포가 아닌 탑10 전체 소개 상한 (DEC-9, F-020). */
    static final int FULL_INTRO_CAP = 15;

    private final int top10MaxRank;
    private final int fullIntroCap;

    SelectionCalculator() {
        this(TOP10_MAX_RANK, FULL_INTRO_CAP);
    }

    /** 테스트용: 실제 목록(탑10은 최대 10개)으로는 상한 15개를 넘길 수 없으므로 탑 범위를 넓혀 확인한다. */
    SelectionCalculator(int top10MaxRank, int fullIntroCap) {
        this.top10MaxRank = top10MaxRank;
        this.fullIntroCap = fullIntroCap;
    }

    /** 오늘 목록의 레포 1개. */
    record TodayEntry(long repoId, int rank, LocalDate lastFullIntroDate) {}

    /**
     * 과거 성공 수집 1번.
     *
     * @param ranks 그날 목록의 레포 ID → 순위. 오늘 목록에 있는 레포만 담아도 된다.
     */
    record PastSnapshot(LocalDate date, Map<Long, Integer> ranks) {}

    /** 소개 행 1개에 들어갈 판정 결과. */
    record Selection(
            long repoId,
            int rank,
            Integer previousRank,
            boolean top10,
            boolean newEntry,
            boolean reentry,
            int top10StreakDays,
            boolean alreadyIntroduced,
            LocalDate prevAppearanceStart,
            LocalDate prevAppearanceEnd,
            Integer prevBestRank,
            IntroVolume plannedVolume,
            ShortReason shortReason) {

        boolean isNewRepo() {
            return newEntry || reentry;
        }
    }

    /**
     * @param today 오늘 성공 수집 목록
     * @param past  오늘 이전의 성공 수집, 날짜 내림차순(첫 원소가 직전 수집). 비어 있으면 첫 성공 수집(기준선)이다.
     * @return 소개 대상(탑10·신규 진입·재등장)만, 순위순. 기준선이면 빈 목록 (F-017)
     */
    List<Selection> select(List<TodayEntry> today, List<PastSnapshot> past) {
        if (past.isEmpty()) {
            return List.of();
        }
        requireDescending(past);
        PastSnapshot previous = past.getFirst();

        List<Draft> drafts = new ArrayList<>();
        for (TodayEntry entry : today.stream().sorted(Comparator.comparingInt(TodayEntry::rank)).toList()) {
            long repoId = entry.repoId();
            boolean top10 = entry.rank() <= top10MaxRank;
            Integer previousRank = previous.ranks().get(repoId);
            boolean seenBefore = past.stream().anyMatch(s -> s.ranks().containsKey(repoId));
            boolean newEntry = previousRank == null && !seenBefore;
            boolean reentry = previousRank == null && seenBefore;
            if (!top10 && !newEntry && !reentry) {
                continue;
            }
            Draft d = new Draft(entry, previousRank, top10, newEntry, reentry);
            d.streak = top10 ? top10Streak(repoId, past) : 0;
            d.alreadyIntroduced = alreadyIntroduced(entry, past);
            if (reentry) {
                fillPreviousAppearance(d, past);
            }
            drafts.add(d);
        }

        planVolumes(drafts);
        return drafts.stream().map(Draft::toSelection).toList();
    }

    /** 오늘부터 거꾸로 성공 수집을 보며 탑10이었던 횟수. 오늘이 탑10일 때만 부른다. */
    private int top10Streak(long repoId, List<PastSnapshot> past) {
        int streak = 1;
        for (PastSnapshot s : past) {
            Integer rank = s.ranks().get(repoId);
            if (rank == null || rank > top10MaxRank) {
                break;
            }
            streak++;
        }
        return streak;
    }

    /** {@code last_full_intro_date}가 있고, 그 날짜 이후 모든 성공 수집에 등장 (02-architecture.md §4.2). */
    private static boolean alreadyIntroduced(TodayEntry entry, List<PastSnapshot> past) {
        LocalDate lastFull = entry.lastFullIntroDate();
        if (lastFull == null) {
            return false;
        }
        return past.stream()
                .filter(s -> s.date().isAfter(lastFull))
                .allMatch(s -> s.ranks().containsKey(entry.repoId()));
    }

    /**
     * 재등장: 가장 최근에 연속으로 등장했던 기간(성공 수집 기준, 실패한 날은 건너뜀)과 그 기간의 최고 순위.
     */
    private static void fillPreviousAppearance(Draft d, List<PastSnapshot> past) {
        long repoId = d.entry.repoId();
        int i = 0;
        while (i < past.size() && !past.get(i).ranks().containsKey(repoId)) {
            i++;
        }
        d.prevEnd = past.get(i).date();
        int best = Integer.MAX_VALUE;
        LocalDate start = d.prevEnd;
        while (i < past.size() && past.get(i).ranks().containsKey(repoId)) {
            start = past.get(i).date();
            best = Math.min(best, past.get(i).ranks().get(repoId));
            i++;
        }
        d.prevStart = start;
        d.prevBest = best;
    }

    /**
     * 계획 분량 (F-019, F-020). 새 레포는 수와 상관없이 전체. 새 레포가 아닌 탑10은 아직 전체 소개를 받지 않았으면
     * 전체(순위 높은 {@code fullIntroCap}개까지, 나머지는 짧은 소개), 이미 소개했으면 짧은 소개.
     * 짧은 소개 대상의 새 릴리스 확인과 변화 소개 승격은 3단계(BE-004)가 한다.
     */
    private void planVolumes(List<Draft> drafts) {
        int fullTop10 = 0;
        for (Draft d : drafts) { // 이미 순위순
            if (d.newEntry || d.reentry) {
                d.volume = IntroVolume.FULL;
            } else if (d.alreadyIntroduced) {
                d.volume = IntroVolume.SHORT;
            } else if (fullTop10 < fullIntroCap) {
                d.volume = IntroVolume.FULL;
                fullTop10++;
            } else {
                d.volume = IntroVolume.SHORT;
                d.shortReason = ShortReason.CAP_EXCEEDED;
            }
        }
    }

    private static void requireDescending(List<PastSnapshot> past) {
        for (int i = 1; i < past.size(); i++) {
            if (!past.get(i - 1).date().isAfter(past.get(i).date())) {
                throw new IllegalArgumentException("과거 수집은 날짜 내림차순이어야 한다: " + past.get(i - 1).date()
                        + ", " + past.get(i).date());
            }
        }
    }

    private static final class Draft {
        final TodayEntry entry;
        final Integer previousRank;
        final boolean top10;
        final boolean newEntry;
        final boolean reentry;
        int streak;
        boolean alreadyIntroduced;
        LocalDate prevStart;
        LocalDate prevEnd;
        Integer prevBest;
        IntroVolume volume;
        ShortReason shortReason;

        Draft(TodayEntry entry, Integer previousRank, boolean top10, boolean newEntry, boolean reentry) {
            this.entry = Objects.requireNonNull(entry);
            this.previousRank = previousRank;
            this.top10 = top10;
            this.newEntry = newEntry;
            this.reentry = reentry;
        }

        Selection toSelection() {
            return new Selection(entry.repoId(), entry.rank(), previousRank, top10, newEntry, reentry, streak,
                    alreadyIntroduced, prevStart, prevEnd, prevBest, volume, shortReason);
        }
    }
}
