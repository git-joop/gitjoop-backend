package com.gitjoop.batch.collect;

/** 1단계 수집 (02-architecture.md §2.3). 구현은 BE-002. */
public interface CollectStep {

    enum Result { SUCCESS, FAILED }

    /** 그날 Trending을 1번 수집해 저장하고 성공 여부를 돌려준다. 재시도하지 않는다. */
    Result run(long runId);
}
