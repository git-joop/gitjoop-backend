package com.gitjoop.batch.collect;

import java.time.LocalDate;
import java.util.List;

public interface TrendingClient {

    List<TrendingItem> fetchDaily();

    default List<TrendingItem> fetchDaily(LocalDate runDate) {
        // 실제 Trending은 지금의 목록만 준다.
        return fetchDaily();
    }

    List<TrendingItem> fetchWeekly(LocalDate runDate);
}
