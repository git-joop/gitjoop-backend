package com.gitjoop.batch.collect;

import java.util.List;

/**
 * GitHub Trending daily 전체 목록 가져오기 (F-014). 구현은 BE-002(jsoup).
 * 다시 시도하지 않는다 (F-016). 네트워크·파싱 오류는 {@link TrendingFetchException}.
 * 값이 빈 항목도 그대로 돌려주고, 성공 판단(F-015)은 {@link CollectStep}이 한다.
 */
public interface TrendingClient {

    List<TrendingItem> fetchDaily();
}
