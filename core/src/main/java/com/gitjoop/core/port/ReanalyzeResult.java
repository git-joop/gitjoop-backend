package com.gitjoop.core.port;

/** {@link AdminBatchPort#reanalyze} 결과 (02-architecture.md §6.5 "실행"). */
public enum ReanalyzeResult {
    /** AI 응답이 성공해 소개를 바꿨다. */
    DONE,
    /** 호출 오류·{@code refusal}·{@code max_tokens}·읽을 수 없음. 소개 내용과 분량은 그대로다. */
    AI_FAILED,
    /** 그날 누적 비용이 하루 한도를 넘었다(같으면 넘지 않음). AI를 부르지 않았다. */
    COST_LIMIT,
    /** 그날 날짜를 잡지 못했다(배치가 도는 중). */
    BATCH_RUNNING,
    /** 그날 상태가 {@code SENT}·{@code SEND_MISSED}가 아니다. */
    NOT_ALLOWED_STATUS,
    /** 그 레포의 그날 상세 수집이 실패했다. */
    NO_DETAIL,
    /** 그날 그 레포의 소개 행이 없다(404). */
    NOT_FOUND
}
