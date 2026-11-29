package com.gitjoop.batch.select;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.gitjoop.batch.select.SelectionFacts.PastSnapshot;
import com.gitjoop.batch.select.SelectionFacts.RepoFacts;
import com.gitjoop.batch.select.SelectionFacts.TodayEntry;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** 선별 사실 계산 단위 테스트 (02-architecture.md §4.2). 실패한 날은 호출하는 쪽이 빼고 넘긴다. */
class SelectionFactsTest {

    static final LocalDate NOV22 = LocalDate.of(2026, 11, 22);
    static final LocalDate NOV23 = NOV22.plusDays(1);
    static final LocalDate NOV24 = NOV22.plusDays(2);

    @Test
    void 첫_성공_수집한_날은_직전_순위가_없고_탑10이면_연속_일수가_1이다() {
        List<RepoFacts> facts = SelectionFacts.compute(
                List.of(new TodayEntry(1, 1), new TodayEntry(10, 10), new TodayEntry(11, 11)), List.of());

        assertThat(facts).containsExactly(
                new RepoFacts(1, 1, null, 1),
                new RepoFacts(10, 10, null, 1),
                new RepoFacts(11, 11, null, 0));
    }

    @Test
    void 직전_순위는_직전_성공_수집의_순위다() {
        // §4.2 예: 11/24 3위, 11/25 성공 수집 → 11/25의 직전 순위 3
        List<RepoFacts> facts = SelectionFacts.compute(List.of(new TodayEntry(7, 1), new TodayEntry(8, 2)),
                List.of(new PastSnapshot(NOV24, Map.of(7L, 3))));

        assertThat(facts.get(0).previousRank()).isEqualTo(3);
        assertThat(facts.get(1).previousRank()).isNull(); // 직전 수집에 없음
    }

    @Test
    void 연속_탑10은_실패한_날을_건너뛰고_탑10_밖이면_끊긴다() {
        // §4.2 예 1: 성공 11/22 5위, 11/23 수집 실패, 11/24 12위, 11/25 2위 → 1
        List<RepoFacts> facts = SelectionFacts.compute(List.of(new TodayEntry(1, 2)), List.of(
                new PastSnapshot(NOV24, Map.of(1L, 12)),
                new PastSnapshot(NOV22, Map.of(1L, 5))));

        assertThat(facts.getFirst().top10StreakDays()).isEqualTo(1);
        assertThat(facts.getFirst().previousRank()).isEqualTo(12);
    }

    @Test
    void 연속_탑10은_실패한_날을_세지_않고_이어서_센다() {
        // §4.2 예 2: 성공 11/23 4위, 11/24 실패, 11/25 2위 → 2
        List<RepoFacts> facts = SelectionFacts.compute(List.of(new TodayEntry(1, 2)), List.of(
                new PastSnapshot(NOV23, Map.of(1L, 4))));

        assertThat(facts.getFirst().top10StreakDays()).isEqualTo(2);
        assertThat(facts.getFirst().previousRank()).isEqualTo(4);
    }

    @Test
    void 연속_탑10은_등장하지_않은_날에서도_끊긴다() {
        List<RepoFacts> facts = SelectionFacts.compute(List.of(new TodayEntry(1, 1)), List.of(
                new PastSnapshot(NOV24, Map.of(1L, 10)),
                new PastSnapshot(NOV23, Map.of()),
                new PastSnapshot(NOV22, Map.of(1L, 1))));

        assertThat(facts.getFirst().top10StreakDays()).isEqualTo(2);
    }

    @Test
    void 오늘_11위_아래면_연속_탑10_일수는_0이다() {
        List<RepoFacts> facts = SelectionFacts.compute(List.of(new TodayEntry(1, 11)), List.of(
                new PastSnapshot(NOV24, Map.of(1L, 1))));

        assertThat(facts.getFirst().top10StreakDays()).isZero();
        assertThat(facts.getFirst().previousRank()).isEqualTo(1);
    }

    @Test
    void 결과는_오늘_목록의_모든_레포를_순위순으로_담는다() {
        List<RepoFacts> facts = SelectionFacts.compute(
                List.of(new TodayEntry(30, 3), new TodayEntry(10, 1), new TodayEntry(20, 2)), List.of());

        assertThat(facts).extracting(RepoFacts::repoId).containsExactly(10L, 20L, 30L);
    }

    @Test
    void 과거_수집은_날짜_내림차순이어야_한다() {
        assertThatThrownBy(() -> SelectionFacts.compute(List.of(new TodayEntry(1, 1)), List.of(
                new PastSnapshot(NOV22, Map.of()), new PastSnapshot(NOV24, Map.of()))))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
