package com.gitjoop.batch.select;

import java.util.Comparator;
import java.util.List;
import java.util.Map;

/**
 * 선별 사실 계산 (02-architecture.md §2.6, §4.2). 오늘 목록의 레포마다 순위·직전 순위를 만든다.
 * 누구를 소개할지는 정하지 않는다({@link SelectionRule}이 정함). DB 없이 값만으로 계산한다.
 *
 * <p>"직전"은 오늘보다 이전 날짜의 <b>성공한</b> 수집 중 가장 최근 것이다. 실패한 날은 호출하는 쪽이 건너뛰고 넘긴다.
 * 연속 탑10 일수는 계산하지 않는다(화면·AI 입력에서 빠짐, 필요해지면 {@code trending_entry} 기록으로 다시 계산).
 */
final class SelectionFacts {

    private SelectionFacts() {}

    /** 오늘 목록의 레포 1개. */
    record TodayEntry(long repoId, int rank) {}

    /**
     * 레포 1개의 사실.
     *
     * @param previousRank 직전 성공 수집의 순위. 직전 수집에 없거나 직전 수집이 없으면(첫 성공 수집한 날) {@code null}
     */
    record RepoFacts(long repoId, int rank, Integer previousRank) {}

    /**
     * @param today         오늘 성공 수집 목록
     * @param previousRanks 직전 성공 수집의 레포 ID → 순위. 오늘 목록에 있는 레포만 담아도 된다.
     *                      비어 있으면 첫 성공 수집한 날이다.
     * @return 오늘 목록의 모든 레포의 사실, 순위순
     */
    static List<RepoFacts> compute(List<TodayEntry> today, Map<Long, Integer> previousRanks) {
        return today.stream()
                .sorted(Comparator.comparingInt(TodayEntry::rank))
                .map(e -> new RepoFacts(e.repoId(), e.rank(), previousRanks.get(e.repoId())))
                .toList();
    }
}
