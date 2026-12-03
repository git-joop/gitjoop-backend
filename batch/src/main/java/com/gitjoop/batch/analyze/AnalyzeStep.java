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

    /**
     * {@link #run(long)}과 같고, 07:50 마감을 볼지 정한다 (01-backend-setup.md §5.1, F-037). 정기 배치(tick)는 {@code true},
     * 시각 규칙 없이 끝까지 도는 실행({@code runDay}: 관리용 명령·관리 페이지 배치 실행)은 {@code false}를 넘긴다.
     * {@code true}여도 설정({@code gitjoop.analyze.deadline-enabled})이 꺼져 있으면 마감을 보지 않는다.
     * 기본 구현은 마감 인자를 보지 않고 {@link #run(long)}을 부른다(테스트의 가짜 단계).
     *
     * @throws java.util.concurrent.CancellationException {@link #run(long)}과 같다
     */
    default void run(long runId, boolean deadline) {
        run(runId);
    }
}
