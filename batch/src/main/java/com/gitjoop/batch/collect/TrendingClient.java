package com.gitjoop.batch.collect;

import java.time.LocalDate;
import java.util.List;

/**
 * GitHub Trending daily 전체 목록 가져오기 (F-014). 실제 구현은 {@link JsoupTrendingClient}(jsoup),
 * {@code local} 프로필은 {@link LocalFakeTrendingClient}.
 * 다시 시도하지 않는다 (F-016). 네트워크·파싱 오류는 {@link TrendingFetchException}.
 * 값이 빈 항목도 그대로 돌려주고, 성공 판단(F-015)은 {@link CollectStep}이 한다.
 */
public interface TrendingClient {

    List<TrendingItem> fetchDaily();

    /**
     * 그날({@code runDate}) 실행분 목록. 실제 Trending은 "지금"의 목록만 주므로 기본은 {@link #fetchDaily()}와 같다.
     * {@code local} 가짜는 실행 날짜에 따라 샘플을 고르려고 이 메서드를 쓴다 (BE-002). {@link CollectStep}은 이 메서드를 부른다.
     */
    default List<TrendingItem> fetchDaily(LocalDate runDate) {
        return fetchDaily();
    }
}
