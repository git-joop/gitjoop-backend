package com.gitjoop.core.port;

/** {@link AdminBatchPort#resendPreview} 결과 (02-architecture.md §6.5 "실행"). */
public enum PreviewResendResult {
    /** 운영자 주소로 1통 보냈다. */
    SENT,
    /** 메일 준비가 끝나지 않았다({@code daily_run.subject} 없음). */
    NOT_PREPARED,
    /** 보내다 예외가 났다. */
    FAILED,
    /** 그날 {@code daily_run} 행이 없다(404). */
    NOT_FOUND
}
