package com.gitjoop.core.admin;

import com.gitjoop.core.describe.DailyAiCost;
import com.gitjoop.core.format.DisplayText;
import com.gitjoop.core.view.admin.AdminChartBarView;
import com.gitjoop.core.view.admin.AdminChartDayView;
import com.gitjoop.core.view.admin.AdminChartLineView;
import com.gitjoop.core.view.admin.AdminChartTickView;
import com.gitjoop.core.view.admin.AdminChartView;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import org.jspecify.annotations.Nullable;

public final class AdminChart {

    private static final int FIRST_DAY_X = 40;
    private static final int DAY_WIDTH = 16;
    private static final int BAR_INSET = 2;
    private static final int BASELINE_Y = 180;
    private static final int PLOT_HEIGHT = 170;
    private static final int STACK_GAP = 1;
    private static final int MIN_STACK_HEIGHT = 1 + STACK_GAP + 1;
    private static final int MIDDLE_TICK = 14;
    private static final BigDecimal MAX_STEPS = BigDecimal.valueOf(4);

    private static final String INTRO = "intro";
    private static final String DESCRIBE = "describe";
    private static final String SUBSCRIBERS = "subscribers";

    private AdminChart() {}

    public static AdminChartView costs(List<LocalDate> dates, Map<LocalDate, DailyAiCost> recorded) {
        Scale scale =
                Scale.of(recorded.values().stream().map(DailyAiCost::total).toList(), BigDecimal.ZERO);
        return chart(
                "최근 30일 날짜별 AI 비용",
                dates,
                recorded,
                scale,
                AdminChart::costLineLabel,
                cost -> "소개 글 " + AdminText.dayCost(cost.intro()) + " · 저장소 설명 " + AdminText.dayCost(cost.describe())
                        + " · 합계 " + AdminText.dayCost(cost.total()),
                (x, cost) -> costBars(x, cost, scale));
    }

    public static AdminChartView subscribers(List<LocalDate> dates, Map<LocalDate, Integer> recorded) {
        Scale scale =
                Scale.of(recorded.values().stream().map(BigDecimal::valueOf).toList(), BigDecimal.ONE);
        return chart(
                "최근 30일 날짜별 활성 구독자 수",
                dates,
                recorded,
                scale,
                value -> value.toPlainString() + "명",
                count -> "활성 " + count + "명",
                (x, count) -> count > 0
                        ? List.of(bar(x, 0, scale.barHeight(BigDecimal.valueOf(count)), SUBSCRIBERS))
                        : List.of());
    }

    private interface Bars<T> {
        List<AdminChartBarView> of(int x, T value);
    }

    private static <T> AdminChartView chart(
            String altLabel,
            List<LocalDate> dates,
            Map<LocalDate, T> recorded,
            Scale scale,
            Function<BigDecimal, String> lineLabel,
            Function<T, String> tip,
            Bars<T> bars) {
        List<AdminChartDayView> days = new ArrayList<>();
        for (int i = 0; i < dates.size(); i++) {
            int x = FIRST_DAY_X + DAY_WIDTH * i;
            T value = recorded.get(dates.get(i));
            days.add(new AdminChartDayView(
                    x,
                    DisplayText.shortDateLabel(dates.get(i)) + " · "
                            + (value == null ? AdminText.NO_RECORD : tip.apply(value)),
                    value == null ? List.of() : bars.of(x + BAR_INSET, value)));
        }
        return new AdminChartView(
                altLabel, sinceLabel(dates, recorded), scale.lines(lineLabel), List.copyOf(days), ticks(dates));
    }

    private static @Nullable String sinceLabel(List<LocalDate> dates, Map<LocalDate, ?> recorded) {
        List<LocalDate> found = dates.stream().filter(recorded::containsKey).toList();
        if (found.isEmpty()) {
            return "아직 기록이 없어요.";
        }
        return found.size() == dates.size() ? null : DisplayText.shortDateLabel(found.getFirst()) + "부터 기록이 있어요.";
    }

    private static List<AdminChartTickView> ticks(List<LocalDate> dates) {
        return Stream.of(0, MIDDLE_TICK, dates.size() - 1)
                .map(i -> new AdminChartTickView(
                        FIRST_DAY_X + DAY_WIDTH * i + DAY_WIDTH / 2, DisplayText.shortDateLabel(dates.get(i))))
                .toList();
    }

    private static List<AdminChartBarView> costBars(int x, DailyAiCost cost, Scale scale) {
        boolean intro = cost.intro().signum() > 0;
        boolean describe = cost.describe().signum() > 0;
        if (intro && describe) {
            int stack = Math.max(MIN_STACK_HEIGHT, scale.barHeight(cost.total()));
            int introHeight = Math.min(scale.barHeight(cost.intro()), stack - STACK_GAP - 1);
            int describeBottom = introHeight + STACK_GAP;
            return List.of(bar(x, 0, introHeight, INTRO), bar(x, describeBottom, stack - describeBottom, DESCRIBE));
        }
        if (intro) {
            return List.of(bar(x, 0, scale.barHeight(cost.intro()), INTRO));
        }
        return describe ? List.of(bar(x, 0, scale.barHeight(cost.describe()), DESCRIBE)) : List.of();
    }

    private static AdminChartBarView bar(int x, int bottom, int height, String tone) {
        return new AdminChartBarView(x, BASELINE_Y - bottom - height, height, tone);
    }

    private static String costLineLabel(BigDecimal value) {
        BigDecimal plain = value.stripTrailingZeros();
        return "$" + (plain.scale() <= 0 ? plain : plain.setScale(Math.max(2, plain.scale()))).toPlainString();
    }

    private record Scale(BigDecimal step, int steps) {

        static Scale of(Collection<BigDecimal> values, BigDecimal minStep) {
            BigDecimal max = values.stream().reduce(BigDecimal.ZERO, BigDecimal::max);
            if (max.signum() == 0) {
                return new Scale(BigDecimal.ONE, 1);
            }
            BigDecimal step = niceAtLeast(max.divide(MAX_STEPS)).max(minStep);
            return new Scale(step, max.divide(step, 0, RoundingMode.CEILING).intValueExact());
        }

        private static BigDecimal niceAtLeast(BigDecimal least) {
            BigDecimal power = BigDecimal.ONE.scaleByPowerOfTen(least.precision() - least.scale() - 1);
            return IntStream.of(1, 2, 5)
                    .mapToObj(n -> power.multiply(BigDecimal.valueOf(n)))
                    .filter(step -> step.compareTo(least) >= 0)
                    .findFirst()
                    .orElseGet(() -> power.scaleByPowerOfTen(1));
        }

        int barHeight(BigDecimal value) {
            return Math.max(1, height(value));
        }

        private int height(BigDecimal value) {
            return value.multiply(BigDecimal.valueOf(PLOT_HEIGHT))
                    .divide(step.multiply(BigDecimal.valueOf(steps)), 0, RoundingMode.HALF_UP)
                    .intValueExact();
        }

        List<AdminChartLineView> lines(Function<BigDecimal, String> label) {
            return IntStream.rangeClosed(0, steps)
                    .mapToObj(n -> {
                        BigDecimal value = step.multiply(BigDecimal.valueOf(n));
                        return new AdminChartLineView(BASELINE_Y - height(value), n == 0 ? null : label.apply(value));
                    })
                    .toList();
        }
    }
}
