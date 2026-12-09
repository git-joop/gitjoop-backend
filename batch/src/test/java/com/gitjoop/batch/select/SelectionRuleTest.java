package com.gitjoop.batch.select;

import static org.assertj.core.api.Assertions.assertThat;

import com.gitjoop.batch.select.SelectionFacts.RepoFacts;
import com.gitjoop.batch.select.SelectionRule.Pick;
import com.gitjoop.core.intro.IntroVolume;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;

/** 선별 규칙 단위 테스트 (02-architecture.md §2.6, DEC-6, DEC-25). */
class SelectionRuleTest {

    final SelectionRule rule = new SelectionRule();

    static List<RepoFacts> ranks(int count) {
        return IntStream.rangeClosed(1, count)
                .mapToObj(r -> new RepoFacts(100 + r, r, null))
                .toList();
    }

    @Test
    void 목록이_25개면_1위부터_10위까지_10개가_모두_전체_소개다() {
        List<Pick> picks = rule.apply(ranks(25));

        assertThat(picks).extracting(p -> p.facts().rank()).containsExactly(1, 2, 3, 4, 5, 6, 7, 8, 9, 10);
        assertThat(picks).extracting(Pick::plannedVolume).containsOnly(IntroVolume.FULL);
    }

    @Test
    void 이전_소개나_직전_순위와_상관없이_탑10이면_전체_소개다() {
        // 어제도 탑10(직전 순위 있음)이었던 레포도 다시 FULL (F-018, F-019)
        List<Pick> picks = rule.apply(List.of(new RepoFacts(1, 1, 1), new RepoFacts(2, 2, 30)));

        assertThat(picks).extracting(Pick::plannedVolume).containsExactly(IntroVolume.FULL, IntroVolume.FULL);
    }

    @Test
    void 목록이_10개보다_적으면_있는_만큼_소개한다() {
        assertThat(rule.apply(ranks(7))).hasSize(7);
    }

    @Test
    void 입력_순서와_상관없이_순위순으로_돌려준다() {
        List<RepoFacts> shuffled = new ArrayList<>(ranks(12));
        Collections.reverse(shuffled);

        assertThat(rule.apply(shuffled))
                .extracting(p -> p.facts().rank())
                .containsExactly(1, 2, 3, 4, 5, 6, 7, 8, 9, 10);
    }

    @Test
    void 탑10은_1위부터_10위까지다() {
        assertThat(SelectionRule.isTop10(1)).isTrue();
        assertThat(SelectionRule.isTop10(10)).isTrue();
        assertThat(SelectionRule.isTop10(11)).isFalse();
    }
}
