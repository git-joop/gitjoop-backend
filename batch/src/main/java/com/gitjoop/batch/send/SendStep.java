package com.gitjoop.batch.send;

/**
 * 6단계 발송 (02-architecture.md §2.3, §2.4). 구현은 BE-013. 한 사람에게 최대 1번.
 * {@code daily_run.status}는 바꾸지 않고 결과만 돌려준다({@code SENT} 전이는 BE-012).
 * 스레드가 인터럽트되면 남은 "대기" 행을 두고 {@link java.util.concurrent.CancellationException}을 던진다(§2.3).
 */
public interface SendStep {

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
