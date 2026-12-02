package com.gitjoop.batch.send;

/**
 * 6단계 발송 (02-architecture.md §2.3, §2.4). 구현은 BE-013. 한 사람에게 최대 1번.
 * {@code daily_run.status}는 바꾸지 않고 결과만 돌려준다({@code SENT} 전이는 BE-012).
 */
public interface SendStep {

    /**
     * 그날 발송 행을 만들고(이미 있으면 그대로) "대기" 행을 보낸다. 행 하나의 실패(발송 오류·렌더링 오류 등)는 그 행만
     * "실패"로 두고 다음 행으로 넘어간다.
     *
     * @throws java.util.concurrent.CancellationException 부른 스레드가 인터럽트되어 중단됨(앱 종료 등). 남은 행은 "대기"로
     *         남아 있다. 스케줄러는 발송 도중 중단으로 끝낸다({@code SENT} + {@code send_interrupted}, 02-architecture.md
     *         §2.2·§2.3). 인터럽트 표시는 켜진 채다.
     * @throws IllegalStateException {@code daily_run.preview}가 없음(준비 안 됨). 발송 행을 만들지 않는다.
     */
    Result run(long runId);

    /**
     * 이번 호출의 발송 결과.
     *
     * @param sent    이번 호출에서 "보냄"이 된 행 수
     * @param failed  이번 호출에서 "실패"가 된 행 수
     * @param skipped 보내려던 사이에 사라진 행 수(발송 중 수신 거부 등)
     */
    record Result(int sent, int failed, int skipped) {}
}
