package com.gitjoop.batch.select;

import static org.assertj.core.api.Assertions.assertThat;

import com.gitjoop.batch.select.SelectionCalculator.PastSnapshot;
import com.gitjoop.batch.select.SelectionCalculator.Selection;
import com.gitjoop.batch.select.SelectionCalculator.TodayEntry;
import com.gitjoop.core.intro.IntroVolume;
import com.gitjoop.core.intro.ShortReason;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;

/** BE-003 판정 규칙 단위 테스트 (planning/03 §3, 02-architecture.md §4.2). */
class SelectionCalculatorTest {

    static final LocalDate D1 = LocalDate.of(2026, 11, 20);
    static final LocalDate D2 = D1.plusDays(1);
    static final LocalDate D3 = D1.plusDays(2);
    static final LocalDate D4 = D1.plusDays(3);
    static final LocalDate D5 = D1.plusDays(4);

    final SelectionCalculator calculator = new SelectionCalculator();

    @Test
    void 과거_성공_수집이_없으면_기준선이라_소개_대상이_없다() {
        assertThat(calculator.select(today(1, 2, 3), List.of())).isEmpty();
    }

    @Test
    void 처음_등장해_3위인_레포는_탑10_신규_진입이고_전체_소개다() {
        // 오늘 1~12위: 1,2,4~12는 어제도 같은 순위. 300번 레포가 처음 3위로 등장.
        List<TodayEntry> today = new ArrayList<>();
        Map<Long, Integer> yesterday = new HashMap<>();
        for (int rank = 1; rank <= 12; rank++) {
            long id = rank == 3 ? 300 : rank;
            today.add(new TodayEntry(id, rank, null));
            if (id != 300) {
                yesterday.put(id, rank);
            }
        }

        Map<Long, Selection> byId = byRepo(calculator.select(today, List.of(new PastSnapshot(D1, yesterday))));

        Selection s = byId.get(300L);
        assertThat(s.top10()).isTrue();
        assertThat(s.newEntry()).isTrue();
        assertThat(s.reentry()).isFalse();
        assertThat(s.previousRank()).isNull();
        assertThat(s.top10StreakDays()).isEqualTo(1);
        assertThat(s.plannedVolume()).isEqualTo(IntroVolume.FULL);
        // 11·12위는 어제도 있었고 탑10이 아니므로 소개하지 않는다
        assertThat(byId).doesNotContainKeys(11L, 12L);
        assertThat(byId).hasSize(10);
    }

    @Test
    void 탑10_밖_신규_진입과_재등장을_구분한다() {
        // 20번: 전에 본 적 없음 → 신규 진입. 21번: D1에 있었고 직전(D2)에 없음 → 재등장. 22번: 직전에도 있음 → 소개 안 함.
        List<PastSnapshot> past = List.of(
                new PastSnapshot(D2, Map.of(22L, 15)),
                new PastSnapshot(D1, Map.of(21L, 7, 22L, 18)));
        List<TodayEntry> today = List.of(
                new TodayEntry(20, 11, null), new TodayEntry(21, 12, null), new TodayEntry(22, 13, null));

        Map<Long, Selection> byId = byRepo(calculator.select(today, past));

        assertThat(byId).containsOnlyKeys(20L, 21L);
        assertThat(byId.get(20L)).extracting(Selection::top10, Selection::newEntry, Selection::reentry)
                .containsExactly(false, true, false);
        assertThat(byId.get(21L)).extracting(Selection::top10, Selection::newEntry, Selection::reentry)
                .containsExactly(false, false, true);
        assertThat(byId.get(20L).plannedVolume()).isEqualTo(IntroVolume.FULL);
        assertThat(byId.get(21L).plannedVolume()).isEqualTo(IntroVolume.FULL);
    }

    @Test
    void 재등장은_지난_연속_등장_기간과_그때_최고_순위를_가진다() {
        // 성공 수집 D1~D5 (오늘 이전). 레포 7: D1(9위), D2(4위), D3(6위) 등장 → D4·D5 없음 → 오늘 재등장.
        // D1 이전 등장 같은 더 오래된 기간은 무시하고 가장 최근 연속 기간만 본다.
        LocalDate d0 = D1.minusDays(5);
        List<PastSnapshot> past = List.of(
                new PastSnapshot(D5, Map.of()),
                new PastSnapshot(D4, Map.of()),
                new PastSnapshot(D3, Map.of(7L, 6)),
                new PastSnapshot(D2, Map.of(7L, 4)),
                new PastSnapshot(D1, Map.of(7L, 9)),
                new PastSnapshot(D1.minusDays(1), Map.of()),
                new PastSnapshot(d0, Map.of(7L, 1)));

        Selection s = calculator.select(List.of(new TodayEntry(7, 2, null)), past).getFirst();

        assertThat(s.reentry()).isTrue();
        assertThat(s.top10()).isTrue();
        assertThat(s.prevAppearanceStart()).isEqualTo(D1);
        assertThat(s.prevAppearanceEnd()).isEqualTo(D3);
        assertThat(s.prevBestRank()).isEqualTo(4);
        assertThat(s.top10StreakDays()).isEqualTo(1);
    }

    @Test
    void 직전_순위와_연속_탑10_일수를_계산한다() {
        // 레포 5: D1 12위, D2 8위, D3 3위 → 오늘 1위 → 직전 순위 3, 연속 탑10 3일(D2, D3, 오늘)
        List<PastSnapshot> past = List.of(
                new PastSnapshot(D3, Map.of(5L, 3)),
                new PastSnapshot(D2, Map.of(5L, 8)),
                new PastSnapshot(D1, Map.of(5L, 12)));

        Selection s = calculator.select(List.of(new TodayEntry(5, 1, null)), past).getFirst();

        assertThat(s.previousRank()).isEqualTo(3);
        assertThat(s.top10StreakDays()).isEqualTo(3);
        assertThat(s.newEntry()).isFalse();
        assertThat(s.reentry()).isFalse();
    }

    @Test
    void 마지막_전체_소개_이후_빠진_적_없는_탑10은_이미_소개한_레포라_짧은_소개다() {
        // 레포 1: D2에 전체 소개, D3·D4 연속 등장 → 이미 소개. 레포 2: D1에 전체 소개, D2에 빠졌다가 D3·D4 등장 → 아님.
        List<PastSnapshot> past = List.of(
                new PastSnapshot(D4, Map.of(1L, 1, 2L, 2)),
                new PastSnapshot(D3, Map.of(1L, 2, 2L, 30)),
                new PastSnapshot(D2, Map.of(1L, 5)),
                new PastSnapshot(D1, Map.of(1L, 9, 2L, 3)));
        List<TodayEntry> today = List.of(new TodayEntry(1, 1, D2), new TodayEntry(2, 2, D1));

        Map<Long, Selection> byId = byRepo(calculator.select(today, past));

        assertThat(byId.get(1L).alreadyIntroduced()).isTrue();
        assertThat(byId.get(1L).plannedVolume()).isEqualTo(IntroVolume.SHORT);
        assertThat(byId.get(1L).shortReason()).isNull();
        assertThat(byId.get(2L).alreadyIntroduced()).isFalse();
        assertThat(byId.get(2L).plannedVolume()).isEqualTo(IntroVolume.FULL);
    }

    @Test
    void 새_레포가_아닌_탑10_전체_소개_대상이_16개면_순위_높은_15개만_전체이고_새_레포는_모두_전체다() {
        // 테스트용 데이터: 탑 범위를 20위까지 넓혀 새 레포가 아닌 전체 소개 대상을 16개 만든다.
        SelectionCalculator wide = new SelectionCalculator(20, SelectionCalculator.FULL_INTRO_CAP);
        Map<Long, Integer> yesterday = new HashMap<>();
        List<TodayEntry> today = new ArrayList<>();
        for (int rank = 1; rank <= 20; rank++) {
            today.add(new TodayEntry(rank, rank, null));
            boolean newRepo = rank == 2 || rank == 9 || rank == 17 || rank == 19;
            if (!newRepo) {
                yesterday.put((long) rank, rank);
            }
        }

        Map<Long, Selection> byId = byRepo(wide.select(today, List.of(new PastSnapshot(D1, yesterday))));

        List<Long> notNewFull = byId.values().stream()
                .filter(s -> !s.isNewRepo() && s.plannedVolume() == IntroVolume.FULL)
                .map(Selection::repoId).sorted().toList();
        assertThat(notNewFull).hasSize(15).containsExactly(1L, 3L, 4L, 5L, 6L, 7L, 8L, 10L, 11L, 12L, 13L, 14L,
                15L, 16L, 18L);
        assertThat(byId.get(20L).plannedVolume()).isEqualTo(IntroVolume.SHORT);
        assertThat(byId.get(20L).shortReason()).isEqualTo(ShortReason.CAP_EXCEEDED);
        for (long id : List.of(2L, 9L, 17L, 19L)) {
            assertThat(byId.get(id).newEntry()).isTrue();
            assertThat(byId.get(id).plannedVolume()).isEqualTo(IntroVolume.FULL);
        }
    }

    @Test
    void 새_레포는_수와_상관없이_전체_소개다() {
        List<TodayEntry> today = new ArrayList<>();
        for (int rank = 1; rank <= 25; rank++) {
            today.add(new TodayEntry(rank, rank, null));
        }

        List<Selection> result = calculator.select(today, List.of(new PastSnapshot(D1, Map.of(999L, 1))));

        assertThat(result).hasSize(25).allSatisfy(s -> {
            assertThat(s.newEntry()).isTrue();
            assertThat(s.plannedVolume()).isEqualTo(IntroVolume.FULL);
        });
    }

    private static List<TodayEntry> today(long... ids) {
        List<TodayEntry> list = new ArrayList<>();
        for (int i = 0; i < ids.length; i++) {
            list.add(new TodayEntry(ids[i], i + 1, null));
        }
        return list;
    }

    private static Map<Long, Selection> byRepo(List<Selection> selections) {
        return selections.stream().collect(Collectors.toMap(Selection::repoId, Function.identity()));
    }
}
