package com.gitjoop.batch.select;

import static org.assertj.core.api.Assertions.assertThat;

import com.gitjoop.batch.select.SelectionFacts.RepoFacts;
import com.gitjoop.batch.select.SelectionRule.Pick;
import com.gitjoop.core.intro.EntryKind;
import com.gitjoop.core.intro.IntroVolume;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.stream.IntStream;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;

/** 선별 규칙 단위 테스트 (02-architecture.md §2.5·§2.6, DEC-6, DEC-25, BE-079). */
class SelectionRuleTest {

    static final LocalDate TODAY = LocalDate.of(2026, 12, 8);

    final SelectionRule rule = new SelectionRule();

    static List<RepoFacts> ranks(int count) {
        return IntStream.rangeClosed(1, count)
                .mapToObj(r -> new RepoFacts(100 + r, r, null, List.of(), null))
                .toList();
    }

    static LocalDate dec(int day) {
        return LocalDate.of(2026, 12, day);
    }

    static LocalDate nov(int day) {
        return LocalDate.of(2026, 11, day);
    }

    Pick pickOn(LocalDate today, List<LocalDate> top10Days, @Nullable LocalDate lastIntroDate) {
        return rule.apply(today, List.of(new RepoFacts(1, 1, null, top10Days, lastIntroDate)))
                .getFirst();
    }

    @Test
    void 목록이_25개면_1위부터_10위까지_10개가_모두_전체_소개다() {
        List<Pick> picks = rule.apply(TODAY, ranks(25));

        assertThat(picks).extracting(p -> p.facts().rank()).containsExactly(1, 2, 3, 4, 5, 6, 7, 8, 9, 10);
        assertThat(picks).extracting(Pick::plannedVolume).containsOnly(IntroVolume.FULL);
    }

    @Test
    void 직전_순위가_있어도_탑10_이력이_없으면_전체_소개고_어제_탑10이었으면_계속_있는_레포_한_줄이다() {
        // 직전 순위(30위)만 있는 레포는 처음 들어온 레포, 어제 1위였던 레포는 계속 있는 레포 (F-018, F-019, DEC-6)
        List<Pick> picks = rule.apply(
                TODAY,
                List.of(
                        new RepoFacts(1, 1, 1, List.of(TODAY.minusDays(1)), TODAY.minusDays(1)),
                        new RepoFacts(2, 2, 30, List.of(), null)));

        assertThat(picks).extracting(Pick::plannedVolume).containsExactly(IntroVolume.LINE, IntroVolume.FULL);
        assertThat(picks).extracting(Pick::entryKind).containsExactly(EntryKind.STAYING, EntryKind.FIRST);
    }

    @Test
    void 목록이_10개보다_적으면_있는_만큼_소개한다() {
        assertThat(rule.apply(TODAY, ranks(7))).hasSize(7);
    }

    @Test
    void 입력_순서와_상관없이_순위순으로_돌려준다() {
        List<RepoFacts> shuffled = new ArrayList<>(ranks(12));
        Collections.reverse(shuffled);

        assertThat(rule.apply(TODAY, shuffled))
                .extracting(p -> p.facts().rank())
                .containsExactly(1, 2, 3, 4, 5, 6, 7, 8, 9, 10);
    }

    @Test
    void 탑10은_1위부터_10위까지다() {
        assertThat(SelectionRule.isTop10(1)).isTrue();
        assertThat(SelectionRule.isTop10(10)).isTrue();
        assertThat(SelectionRule.isTop10(11)).isFalse();
    }

    // ── 새로 들어온 레포와 계속 있는 레포 (BE-079) ─────────────────

    @Test
    void 탑10_이력이_없으면_처음_들어온_레포이고_연속_구간은_오늘_시작한다() {
        Pick pick = pickOn(TODAY, List.of(), null);

        assertThat(pick)
                .isEqualTo(new Pick(
                        new RepoFacts(1, 1, null, List.of(), null),
                        EntryKind.FIRST,
                        IntroVolume.FULL,
                        TODAY,
                        null,
                        null));
    }

    @Test
    void 마지막으로_탑10에_있었던_날이_6일_전이면_계속_있는_레포다() {
        Pick pick = pickOn(dec(7), List.of(dec(1)), dec(1));

        assertThat(pick.entryKind()).isEqualTo(EntryKind.STAYING);
        assertThat(pick.plannedVolume()).isEqualTo(IntroVolume.LINE);
        assertThat(pick.streakStartDate()).isEqualTo(dec(1));
        assertThat(pick.returnCount()).isNull();
        assertThat(pick.lastIntroDate()).isNull();
    }

    @Test
    void 마지막으로_탑10에_있었던_날이_7일_전이면_다시_돌아온_레포다() {
        Pick pick = pickOn(dec(8), List.of(dec(1)), dec(1));

        assertThat(pick.entryKind()).isEqualTo(EntryKind.RETURNED);
        assertThat(pick.plannedVolume()).isEqualTo(IntroVolume.RETURN);
        assertThat(pick.streakStartDate()).isEqualTo(dec(8));
        assertThat(pick.returnCount()).isEqualTo(1);
        assertThat(pick.lastIntroDate()).isEqualTo(dec(1));
    }

    @Test
    void 마지막으로_탑10에_있었던_날이_8일_전이어도_다시_돌아온_레포다() {
        Pick pick = pickOn(dec(9), List.of(dec(1)), dec(1));

        assertThat(pick.entryKind()).isEqualTo(EntryKind.RETURNED);
        assertThat(pick.plannedVolume()).isEqualTo(IntroVolume.RETURN);
        assertThat(pick.returnCount()).isEqualTo(1);
    }

    @Test
    void 빠졌다_다시_들어와도_7일_안이면_연속_구간이_이어진다() {
        // 12/3 FIRST, 12/4 탑10, 12/5·12/6 탑10 밖, 12/7 탑10 → STAYING, 연속 구간 12/3 (§2.5 예)
        Pick pick = pickOn(dec(7), List.of(dec(4), dec(3)), dec(3));

        assertThat(pick.entryKind()).isEqualTo(EntryKind.STAYING);
        assertThat(pick.streakStartDate()).isEqualTo(dec(3));
    }

    @Test
    void 연속_구간은_7일_이상_끊긴_곳에서_멈춘다() {
        // 11/20(끊김 7일) → 11/27, 12/2(5일) → 오늘 12/6(4일). 연속 구간 시작은 11/27
        Pick pick = pickOn(dec(6), List.of(nov(20), nov(27), dec(2)), nov(20));

        assertThat(pick.entryKind()).isEqualTo(EntryKind.STAYING);
        assertThat(pick.streakStartDate()).isEqualTo(nov(27));
    }

    @Test
    void 연속_구간은_6일_차이면_이어지고_7일_차이면_끊긴다() {
        assertThat(pickOn(dec(10), List.of(nov(27), dec(3), dec(9)), null).streakStartDate())
                .as("11/27 → 12/3은 6일 차라 이어짐")
                .isEqualTo(nov(27));
        assertThat(pickOn(dec(10), List.of(nov(26), dec(3), dec(9)), null).streakStartDate())
                .as("11/26 → 12/3은 7일 차라 끊김")
                .isEqualTo(dec(3));
    }

    @Test
    void 다시_돌아온_횟수는_7일_이상_빠진_곳의_수이고_마지막_소개일을_담는다() {
        // 탑10에 있었던 날 11/1, 11/20, 오늘 12/8 → 끊긴 곳 2번
        Pick pick = pickOn(dec(8), List.of(nov(1), nov(20)), nov(20));

        assertThat(pick.entryKind()).isEqualTo(EntryKind.RETURNED);
        assertThat(pick.returnCount()).isEqualTo(2);
        assertThat(pick.lastIntroDate()).isEqualTo(nov(20));
        assertThat(pick.streakStartDate()).isEqualTo(dec(8));
    }

    @Test
    void 마지막_소개일이_없는_다시_돌아온_레포는_전체_소개다() {
        Pick pick = pickOn(dec(8), List.of(dec(1)), null);

        assertThat(pick.entryKind()).isEqualTo(EntryKind.RETURNED);
        assertThat(pick.plannedVolume()).isEqualTo(IntroVolume.FULL);
        assertThat(pick.lastIntroDate()).isNull();
        assertThat(pick.returnCount()).isEqualTo(1);
    }

    @Test
    void 계속_있는_레포는_마지막_소개일이_있어도_담지_않는다() {
        Pick pick = pickOn(dec(2), List.of(dec(1)), dec(1));

        assertThat(pick.lastIntroDate()).isNull();
        assertThat(pick.returnCount()).isNull();
    }
}
