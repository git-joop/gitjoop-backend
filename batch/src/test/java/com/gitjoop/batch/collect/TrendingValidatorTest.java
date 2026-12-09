package com.gitjoop.batch.collect;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;

/** 수집 성공 판단 (F-015). */
class TrendingValidatorTest {

    private static List<TrendingItem> items(int count) {
        return new ArrayList<>(IntStream.rangeClosed(1, count)
                .mapToObj(i -> new TrendingItem(i, "owner/repo" + i, "설명", "Java", 1000 + i, 10 + i))
                .toList());
    }

    @Test
    void 레포_10개는_성공이다() {
        assertThat(TrendingValidator.failureReason(items(10))).isEmpty();
    }

    @Test
    void 레포_9개는_실패다() {
        assertThat(TrendingValidator.failureReason(items(9)))
                .hasValueSatisfying(r -> assertThat(r).contains("10개 미만"));
        assertThat(TrendingValidator.failureReason(List.of())).isPresent();
        assertThat(TrendingValidator.failureReason(null)).isPresent();
    }

    @Test
    void 이름_순위_스타_수가_빈_항목이_있으면_실패다() {
        List<TrendingItem> noName = items(12);
        noName.set(3, new TrendingItem(4, null, "설명", "Java", 1, 1));
        List<TrendingItem> blankName = items(12);
        blankName.set(3, new TrendingItem(4, " ", "설명", "Java", 1, 1));
        List<TrendingItem> noRank = items(12);
        noRank.set(3, new TrendingItem(null, "a/b", "설명", "Java", 1, 1));
        List<TrendingItem> noTotal = items(12);
        noTotal.set(3, new TrendingItem(4, "a/b", "설명", "Java", null, 1));
        List<TrendingItem> noToday = items(12);
        noToday.set(3, new TrendingItem(4, "a/b", "설명", "Java", 1, null));

        assertThat(TrendingValidator.failureReason(noName))
                .hasValueSatisfying(r -> assertThat(r).contains("이름"));
        assertThat(TrendingValidator.failureReason(blankName))
                .hasValueSatisfying(r -> assertThat(r).contains("이름"));
        assertThat(TrendingValidator.failureReason(noRank))
                .hasValueSatisfying(r -> assertThat(r).contains("순위"));
        assertThat(TrendingValidator.failureReason(noTotal))
                .hasValueSatisfying(r -> assertThat(r).contains("총 스타"));
        assertThat(TrendingValidator.failureReason(noToday))
                .hasValueSatisfying(r -> assertThat(r).contains("오늘 스타"));
    }

    @Test
    void 설명과_언어는_비어도_성공이다() {
        List<TrendingItem> list = items(10);
        list.set(0, new TrendingItem(1, "a/b", null, null, 1, 0));
        assertThat(TrendingValidator.failureReason(list)).isEmpty();
    }

    @Test
    void 같은_레포나_순위가_두_번_나오면_실패다() {
        List<TrendingItem> dupName = items(10);
        dupName.set(1, new TrendingItem(2, "owner/repo1", null, null, 1, 1));
        List<TrendingItem> dupRank = items(10);
        dupRank.set(1, new TrendingItem(1, "x/y", null, null, 1, 1));

        assertThat(TrendingValidator.failureReason(dupName)).isPresent();
        assertThat(TrendingValidator.failureReason(dupRank)).isPresent();
    }
}
