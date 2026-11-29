package com.gitjoop.batch.select;

import static org.assertj.core.api.Assertions.assertThat;

import com.gitjoop.batch.select.SelectionFacts.RepoFacts;
import com.gitjoop.batch.select.SelectionFacts.TodayEntry;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** 선별 사실 계산 단위 테스트 (02-architecture.md §4.2). 직전 성공 수집은 호출하는 쪽이 실패한 날을 건너뛰고 고른다. */
class SelectionFactsTest {

    @Test
    void 첫_성공_수집한_날은_직전_순위가_없다() {
        List<RepoFacts> facts = SelectionFacts.compute(
                List.of(new TodayEntry(1, 1), new TodayEntry(10, 10), new TodayEntry(11, 11)), Map.of());

        assertThat(facts).containsExactly(
                new RepoFacts(1, 1, null),
                new RepoFacts(10, 10, null),
                new RepoFacts(11, 11, null));
    }

    @Test
    void 직전_순위는_직전_성공_수집의_순위다() {
        // §4.2 예: 11/24 3위, 11/25 성공 수집 → 11/25의 직전 순위 3
        List<RepoFacts> facts = SelectionFacts.compute(List.of(new TodayEntry(7, 1), new TodayEntry(8, 2)),
                Map.of(7L, 3));

        assertThat(facts.get(0).previousRank()).isEqualTo(3);
        assertThat(facts.get(1).previousRank()).isNull(); // 직전 수집에 없음
    }

    @Test
    void 오늘_11위_아래_레포도_직전_순위를_계산한다() {
        List<RepoFacts> facts = SelectionFacts.compute(List.of(new TodayEntry(1, 11)), Map.of(1L, 1));

        assertThat(facts).containsExactly(new RepoFacts(1, 11, 1));
    }

    @Test
    void 결과는_오늘_목록의_모든_레포를_순위순으로_담는다() {
        List<RepoFacts> facts = SelectionFacts.compute(
                List.of(new TodayEntry(30, 3), new TodayEntry(10, 1), new TodayEntry(20, 2)), Map.of());

        assertThat(facts).extracting(RepoFacts::repoId).containsExactly(10L, 20L, 30L);
    }
}
