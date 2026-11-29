package com.gitjoop.batch.analyze;

/** 4단계 AI 분석 (02-architecture.md §2.3). 구현은 BE-005. 07:50 마감·하루 비용 한도를 지킨다. */
public interface AnalyzeStep {

    /**
     * 그날 AI 대기 행을 분석한다. 정상으로 돌아오면 대기 행이 남지 않는다.
     *
     * @throws java.util.concurrent.CancellationException 부른 스레드가 인터럽트되어 중단됨(앱 종료 등). 남은 행은 대기로
     *         남아 있으므로 다음 단계로 넘어가지 말고, 재시작 때 이 단계를 다시 부른다. 인터럽트 표시는 되살려 둔다.
     */
    void run(long runId);
}
