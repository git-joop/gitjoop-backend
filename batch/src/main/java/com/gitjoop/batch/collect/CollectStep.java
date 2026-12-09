package com.gitjoop.batch.collect;

/** 1단계 수집 (02-architecture.md §2.3). 구현은 BE-002. */
public interface CollectStep {

    enum Result {
        SUCCESS,
        FAILED
    }

    /**
     * 그날 Trending을 1번 수집해 저장하고 성공 여부를 돌려준다. 재시도하지 않는다.
     *
     * @throws java.util.concurrent.CancellationException 부른 스레드가 인터럽트되어 중단됨(앱 종료 등). 그날 수집 스냅샷을
     *         만들지 않았으므로 실패로 보지 말고, 재시작 때 이 단계를 다시 부른다. 인터럽트 표시는 켜진 채다.
     */
    Result run(long runId);
}
