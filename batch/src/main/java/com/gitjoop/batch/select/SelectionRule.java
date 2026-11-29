package com.gitjoop.batch.select;

import com.gitjoop.batch.select.SelectionFacts.RepoFacts;
import com.gitjoop.core.intro.IntroVolume;
import java.util.Comparator;
import java.util.List;

/**
 * 선별 규칙 (02-architecture.md §2.6, DEC-25). 어느 레포를 어떤 계획 분량으로 소개할지 정하는 <b>유일한 곳</b>이다.
 *
 * <p>지금 규칙: 1~10위 10개 모두 전체 소개({@link IntroVolume#FULL}), 11위 아래는 소개 대상이 아니다 (DEC-6, F-018, F-019).
 * 이전에 소개했는지는 보지 않으므로 어제 전체 소개한 레포도 오늘 탑10이면 다시 전체 소개다.
 *
 * <p>규칙은 인터페이스·설정값으로 고르게 만들지 않는다. 규칙이 바뀌면 이 클래스(와 필요하면 {@link SelectionFacts})만 고친다.
 * 짧은 소개로 바꾸는 실패 처리(F-024, F-025, F-032)는 규칙이 아니라 뒤 단계에 있다.
 */
final class SelectionRule {

    /** 탑10의 마지막 순위 (F-018). {@code introduction.is_top10} 저장도 {@link #isTop10}을 부른다. */
    static final int TOP10_MAX_RANK = 10;

    /** 소개 대상 1개: 레포의 사실과 계획 분량. */
    record Pick(RepoFacts facts, IntroVolume plannedVolume) {}

    static boolean isTop10(int rank) {
        return rank >= 1 && rank <= TOP10_MAX_RANK;
    }

    /**
     * @param facts 오늘 목록의 레포마다 계산한 사실 (순서 상관없음)
     * @return 소개 대상과 계획 분량, 순위순
     */
    List<Pick> apply(List<RepoFacts> facts) {
        return facts.stream()
                .filter(f -> isTop10(f.rank()))
                .sorted(Comparator.comparingInt(RepoFacts::rank))
                .map(f -> new Pick(f, IntroVolume.FULL))
                .toList();
    }
}
