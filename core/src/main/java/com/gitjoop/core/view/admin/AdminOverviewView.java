package com.gitjoop.core.view.admin;

import java.util.List;

public record AdminOverviewView(
        List<AdminTileView> tiles,
        AdminChartView costChart,
        AdminChartView subscriberChart,
        List<AdminDayNumbersView> days) {}
