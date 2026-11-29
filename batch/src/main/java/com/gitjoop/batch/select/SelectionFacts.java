package com.gitjoop.batch.select;

import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

/**
 * 선별 사실 계산 (02-architecture.md §2.6, §4.2). 오늘 목록의 레포마다 순위·직전 순위·연속 탑10 일수를 만든다.
 * 누구를 소개할지는 정하지 않는다({@link SelectionRule}이 정함). DB 없이 값만으로 계산한다.
 *
 * <p>입력의 "과거"는 오늘보다 이전 날짜의 <b>성공한</b> 수집뿐이다. 실패한 날은 호출하는 쪽이 빼고 넘기므로,
 * 여기서는 실패한 날이 아예 없는 것처럼 계산된다 (직전 수집 = 마지막 성공 수집, 실패한 날은 건너뛰고 세지 않음).
 */
final class SelectionFacts {

    private SelectionFacts() {}

    /** 오늘 목록의 레포 1개. */
    record TodayEntry(long repoId, int rank) {}

    /**
     * 과거 성공 수집 1번.
     *
     * @param ranks 그날 목록의 레포 ID → 순위. 오늘 목록에 있는 레포만 담아도 된다.
     */
    record PastSnapshot(LocalDate date, Map<Long, Integer> ranks) {}

    /**
     * 레포 1개의 사실.
     *
     * @param previousRank    직전 성공 수집의 순위. 직전 수집에 없거나 직전 수집이 없으면(첫 성공 수집한 날) {@code null}
     * @param top10StreakDays 오늘이 탑10이면 오늘부터 끊기지 않고 탑10이었던 성공 수집 횟수(오늘 포함), 아니면 0
     */
    record RepoFacts(long repoId, int rank, Integer previousRank, int top10StreakDays) {}

    /**
     * @param today 오늘 성공 수집 목록
     * @param past  오늘 이전의 성공 수집, 날짜 내림차순(첫 원소가 직전 수집). 비어 있으면 첫 성공 수집한 날이다.
     * @return 오늘 목록의 모든 레포의 사실, 순위순
     */
    static List<RepoFacts> compute(List<TodayEntry> today, List<PastSnapshot> past) {
        requireDescending(past);
        Map<Long, Integer> previous = past.isEmpty() ? Map.of() : past.getFirst().ranks();
        return today.stream()
                .sorted(Comparator.comparingInt(TodayEntry::rank))
                .map(e -> new RepoFacts(e.repoId(), e.rank(), previous.get(e.repoId()),
                        top10Streak(e, past)))
                .toList();
    }

    /** 오늘부터 거꾸로 성공 수집을 보며 끊기지 않고 탑10이었던 횟수. */
    private static int top10Streak(TodayEntry entry, List<PastSnapshot> past) {
        if (!SelectionRule.isTop10(entry.rank())) {
            return 0;
        }
        int streak = 1;
        for (PastSnapshot s : past) {
            Integer rank = s.ranks().get(entry.repoId());
            if (rank == null || !SelectionRule.isTop10(rank)) {
                break;
            }
            streak++;
        }
        return streak;
    }

    private static void requireDescending(List<PastSnapshot> past) {
        for (int i = 1; i < past.size(); i++) {
            if (!past.get(i - 1).date().isAfter(past.get(i).date())) {
                throw new IllegalArgumentException("과거 수집은 날짜 내림차순이어야 한다: " + past.get(i - 1).date()
                        + ", " + past.get(i).date());
            }
        }
    }
}
