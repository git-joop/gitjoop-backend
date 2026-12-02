package com.gitjoop.batch.detail;

/** 3단계 상세 수집·변화 계산 (02-architecture.md §2.3). 구현은 BE-004. */
public interface DetailStep {

    /**
     * 그날 소개 행이 있는 레포 중 아직 상세 수집 기록이 없는 것을 수집한다. 레포 하나의 실패(GitHub 오류·예기치 못한 오류)는
     * 그 레포만 실패 기록과 짧은 소개로 두고 다음 레포로 넘어간다.
     *
     * @throws java.util.concurrent.CancellationException 부른 스레드가 인터럽트되어 중단됨(앱 종료 등). 아직 처리하지 않은
     *         레포는 기록 없이 남아 있으므로 다음 단계로 넘어가지 말고, 재시작 때 이 단계를 다시 부른다. 인터럽트 표시는 켜진 채다.
     */
    void run(long runId);
}
