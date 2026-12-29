package com.gitjoop.core.admin;

import static org.assertj.core.api.Assertions.assertThat;

import com.gitjoop.core.describe.DailyAiCost;
import com.gitjoop.core.view.admin.AdminChartBarView;
import com.gitjoop.core.view.admin.AdminChartDayView;
import com.gitjoop.core.view.admin.AdminChartLineView;
import com.gitjoop.core.view.admin.AdminChartTickView;
import com.gitjoop.core.view.admin.AdminChartView;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** BE-152: 운영 현황 그래프의 눈금과 막대 좌표 (04-ui-design.md §10.4). */
class AdminChartTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 12, 29);
    private static final List<LocalDate> DATES =
            TODAY.minusDays(29).datesUntil(TODAY.plusDays(1)).toList();

    private static DailyAiCost cost(String intro, String describe) {
        return new DailyAiCost(new BigDecimal(intro), new BigDecimal(describe));
    }

    private static Map<LocalDate, DailyAiCost> everyDay(DailyAiCost cost) {
        Map<LocalDate, DailyAiCost> costs = new HashMap<>();
        DATES.forEach(date -> costs.put(date, cost));
        return costs;
    }

    private static AdminChartView withToday(String intro, String describe) {
        Map<LocalDate, DailyAiCost> costs = everyDay(DailyAiCost.ZERO);
        costs.put(TODAY, cost(intro, describe));
        return AdminChart.costs(DATES, costs);
    }

    private static List<AdminChartBarView> todayBars(AdminChartView chart) {
        return chart.days().getLast().bars();
    }

    @Test
    void 날짜는_오래된_날부터_30칸이고_칸_폭은_16이며_첫날_15번째_오늘에_날짜가_있다() {
        AdminChartView chart = withToday("1", "1");

        assertThat(chart.days()).hasSize(30);
        assertThat(chart.days().getFirst().x()).isEqualTo(40);
        assertThat(chart.days().get(1).x()).isEqualTo(56);
        assertThat(chart.days().getLast().x()).isEqualTo(504);
        assertThat(chart.days().getFirst().tip()).startsWith("11/30 · ");
        assertThat(chart.days().getLast().tip()).startsWith("12/29 · ");
        assertThat(chart.ticks()).extracting(AdminChartTickView::label).containsExactly("11/30", "12/14", "12/29");
        assertThat(chart.ticks()).extracting(AdminChartTickView::x).containsExactly(48, 272, 512);
        assertThat(chart.altLabel()).isEqualTo("최근 30일 날짜별 AI 비용");
    }

    @ParameterizedTest
    @CsvSource(
            delimiter = '|',
            value = {
                "0.3 | $0.10,$0.20,$0.30 | 123,67,10",
                "3.2 | $1,$2,$3,$4 | 137,95,52,10",
                "24 | $10,$20,$30 | 123,67,10",
                "4 | $1,$2,$3,$4 | 137,95,52,10",
                "4.01 | $2,$4,$6 | 123,67,10",
                "1.5 | $0.50,$1,$1.50 | 123,67,10",
                "0.003 | $0.001,$0.002,$0.003 | 123,67,10",
            })
    void 비용_눈금은_1_2_5의_간격이고_0에는_라벨이_없다(String max, String labels, String ys) {
        List<AdminChartLineView> lines = withToday(max, "0").lines();

        assertThat(lines.getFirst()).isEqualTo(new AdminChartLineView(180, null));
        List<AdminChartLineView> above = lines.subList(1, lines.size());
        assertThat(above).extracting(AdminChartLineView::label).containsExactly(labels.split(","));
        assertThat(above).extracting(l -> String.valueOf(l.y())).containsExactly(ys.split(","));
    }

    @Test
    void 모두_0이거나_기록이_없으면_맨_위가_1이고_막대가_없다() {
        AdminChartView zero = AdminChart.costs(DATES, everyDay(DailyAiCost.ZERO));
        AdminChartView none = AdminChart.costs(DATES, Map.of());

        for (AdminChartView chart : List.of(zero, none)) {
            assertThat(chart.lines())
                    .containsExactly(new AdminChartLineView(180, null), new AdminChartLineView(10, "$1"));
            assertThat(chart.days()).hasSize(30).allMatch(d -> d.bars().isEmpty());
        }
        assertThat(zero.days().getLast().tip()).isEqualTo("12/29 · 소개 글 $0.00 · 저장소 설명 $0.00 · 합계 $0.00");
        assertThat(zero.sinceLabel()).isNull();
        assertThat(none.days().getLast().tip()).isEqualTo("12/29 · 기록 없음");
        assertThat(none.sinceLabel()).isEqualTo("아직 기록이 없어요.");
        assertThat(AdminChart.subscribers(DATES, Map.of()).lines())
                .containsExactly(new AdminChartLineView(180, null), new AdminChartLineView(10, "1명"));
    }

    @Test
    void 소개_글_위에_저장소_설명을_1_띄워_쌓는다() {
        AdminChartView chart = withToday("0.668", "2.221");

        assertThat(chart.days().getLast().tip()).isEqualTo("12/29 · 소개 글 $0.67 · 저장소 설명 $2.22 · 합계 $2.89");
        assertThat(todayBars(chart))
                .containsExactly(
                        new AdminChartBarView(506, 142, 38, "intro"), new AdminChartBarView(506, 16, 125, "describe"));
    }

    @ParameterizedTest
    @CsvSource({
        "0.3,0",
        "3.2,0",
        "24,0",
        "0,24",
        "4,0.0001",
        "0.0001,4",
        "3.999,0.001",
        "0.001,3.999",
        "2,2",
        "0.0001,0.0001",
        "20,20",
        "19.9999,0.0001"
    })
    void 막대는_y_10에서_180을_벗어나지_않고_0보다_크면_1_이상이며_겹치지_않는다(String intro, String describe) {
        Map<LocalDate, DailyAiCost> costs = everyDay(cost("0.0001", "0.0001"));
        costs.put(TODAY, cost(intro, describe));
        AdminChartView chart = AdminChart.costs(DATES, costs);

        assertThat(chart.days()).allSatisfy(day -> {
            assertThat(day.bars()).isNotEmpty();
            int bottom = 180;
            for (AdminChartBarView bar : day.bars()) {
                assertThat(bar.x()).isEqualTo(day.x() + 2);
                assertThat(bar.height()).isPositive();
                assertThat(bar.y()).isGreaterThanOrEqualTo(10);
                assertThat(bar.y() + bar.height()).isEqualTo(bottom);
                bottom = bar.y() - 1;
            }
        });
        assertThat(chart.days().getFirst().bars())
                .extracting(AdminChartBarView::tone)
                .containsExactly("intro", "describe");
    }

    @Test
    void 구독자_눈금은_1명보다_작게_나누지_않고_값이_글자로_있다() {
        AdminChartView one = AdminChart.subscribers(DATES, Map.of(TODAY, 1));
        assertThat(one.lines()).extracting(AdminChartLineView::label).containsExactly(null, "1명");

        AdminChartView many = AdminChart.subscribers(DATES, Map.of(TODAY.minusDays(3), 0, TODAY, 34));
        assertThat(many.lines())
                .extracting(AdminChartLineView::label)
                .containsExactly(null, "10명", "20명", "30명", "40명");
        assertThat(many.altLabel()).isEqualTo("최근 30일 날짜별 활성 구독자 수");
        assertThat(many.sinceLabel()).isEqualTo("12/26부터 기록이 있어요.");
        AdminChartDayView zero = many.days().get(26);
        assertThat(zero.tip()).isEqualTo("12/26 · 활성 0명");
        assertThat(zero.bars()).isEmpty();
        assertThat(many.days().get(27).tip()).isEqualTo("12/27 · 기록 없음");
        assertThat(many.days().getLast().tip()).isEqualTo("12/29 · 활성 34명");
        assertThat(todayBars(many)).containsExactly(new AdminChartBarView(506, 35, 145, "subscribers"));
    }
}
