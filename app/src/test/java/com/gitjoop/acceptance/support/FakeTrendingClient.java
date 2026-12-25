package com.gitjoop.acceptance.support;

import com.gitjoop.batch.collect.TrendingClient;
import com.gitjoop.batch.collect.TrendingFetchException;
import com.gitjoop.batch.collect.TrendingItem;
import java.time.LocalDate;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * 가짜 Trending. 네트워크에 나가지 않고, 테스트가 고른 목록을 돌려준다.
 * 목록은 {@link TrendingFixtures}의 시나리오(정상·9개·빈 스타 수)나 직접 만든 목록을 쓴다.
 * 기본값은 {@link TrendingFixtures#normal()} (25개). 주간 목록은 정하지 않으면 네트워크 오류다.
 */
public class FakeTrendingClient implements TrendingClient {

    private volatile List<TrendingItem> items;
    private volatile RuntimeException failure;
    private final AtomicInteger calls = new AtomicInteger();
    private volatile List<TrendingItem> weeklyItems;
    private final AtomicInteger weeklyCalls = new AtomicInteger();

    public FakeTrendingClient() {
        reset();
    }

    public void reset() {
        items = TrendingFixtures.normal();
        failure = null;
        calls.set(0);
        weeklyItems = null;
        weeklyCalls.set(0);
    }

    /** 다음 호출부터 이 목록을 돌려준다. */
    public void respondWith(List<TrendingItem> items) {
        this.items = List.copyOf(items);
        this.failure = null;
    }

    /** 다음 호출부터 네트워크 오류처럼 {@link TrendingFetchException}을 던진다. */
    public void failWithNetworkError() {
        this.failure = new TrendingFetchException("가짜 네트워크 오류 (acceptance)");
    }

    /** 지금까지 {@link #fetchDaily()}가 불린 횟수 (재시도 없음 확인용, F-016). */
    public int calls() {
        return calls.get();
    }

    /** 다음 주간 호출부터 이 목록을 돌려준다. */
    public void respondWeeklyWith(List<TrendingItem> items) {
        this.weeklyItems = List.copyOf(items);
    }

    /** 지금까지 {@link #fetchWeekly(LocalDate)}가 불린 횟수. {@link #calls()}에는 들어가지 않는다. */
    public int weeklyCalls() {
        return weeklyCalls.get();
    }

    @Override
    public List<TrendingItem> fetchWeekly(LocalDate runDate) {
        weeklyCalls.incrementAndGet();
        List<TrendingItem> weekly = weeklyItems;
        if (weekly == null) {
            throw new TrendingFetchException("가짜 주간 네트워크 오류 (acceptance)");
        }
        return weekly;
    }

    @Override
    public List<TrendingItem> fetchDaily() {
        calls.incrementAndGet();
        RuntimeException f = failure;
        if (f != null) {
            throw f;
        }
        return items;
    }
}
