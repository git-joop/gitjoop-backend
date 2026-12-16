package com.gitjoop.acceptance.support;

import com.gitjoop.batch.collect.TrendingItem;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.IntStream;

/**
 * 가짜 Trending 목록 시나리오. 01-backend-setup.md §7의 "F-015 실패 조건별" 입력을 목록으로 만든다.
 * 레포 이름은 {@code owner{n}/repo{n}} 형식이고, 순위 n의 스타 수는 순위가 높을수록 크다.
 */
public final class TrendingFixtures {

    /** 실제 Trending daily 페이지의 보통 개수. */
    public static final int NORMAL_SIZE = 25;

    private TrendingFixtures() {}

    /** 정상: 25개, 빈 값 없음. */
    public static List<TrendingItem> normal() {
        return items(NORMAL_SIZE);
    }

    /** 실패 조건: 9개 (10개 미만, F-015). */
    public static List<TrendingItem> nineItems() {
        return items(9);
    }

    /** 실패 조건: 5위 항목의 총 스타 수가 비어 있음 (F-015). */
    public static List<TrendingItem> blankStars() {
        List<TrendingItem> list = new ArrayList<>(normal());
        TrendingItem fifth = list.get(4);
        list.set(
                4,
                new TrendingItem(
                        fifth.rank(),
                        fifth.fullName(),
                        fifth.description(),
                        fifth.language(),
                        null,
                        fifth.todayStars()));
        return List.copyOf(list);
    }

    /** 1위부터 count위까지. */
    public static List<TrendingItem> items(int count) {
        return IntStream.rangeClosed(1, count).mapToObj(TrendingFixtures::item).toList();
    }

    /**
     * 1위부터 count위까지, 이름이 {@code {owner}{n}/repo{n}}인 목록. 여러 날을 돌리는 테스트에서 다른 날과 겹치지 않는 탑10을
     * 만들 때 쓴다(겹치면 둘째 날부터 계속 있는 레포 한 줄이 된다, BE-079).
     */
    public static List<TrendingItem> items(int count, String owner) {
        return IntStream.rangeClosed(1, count)
                .mapToObj(rank -> item(rank, owner + rank + "/repo" + rank))
                .toList();
    }

    /** 순위 rank의 기본 항목. */
    public static TrendingItem item(int rank) {
        return item(rank, "owner" + rank + "/repo" + rank);
    }

    /** 이름을 정한 항목 (다른 날과 같은 레포를 만들 때). */
    public static TrendingItem item(int rank, String fullName) {
        return new TrendingItem(
                rank,
                fullName,
                "Description of " + fullName,
                rank % 2 == 0 ? "Java" : "TypeScript",
                10_000 - rank * 100,
                1_000 - rank * 10);
    }
}
