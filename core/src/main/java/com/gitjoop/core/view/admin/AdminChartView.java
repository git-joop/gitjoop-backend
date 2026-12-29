package com.gitjoop.core.view.admin;

import java.util.List;
import org.jspecify.annotations.Nullable;

public record AdminChartView(
        String altLabel,
        @Nullable String sinceLabel,
        List<AdminChartLineView> lines,
        List<AdminChartDayView> days,
        List<AdminChartTickView> ticks) {}
