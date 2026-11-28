package com.gitjoop.core.delivery;

/** 발송 행 상태 (02-architecture.md §2.4). SENDING·FAILED 행은 다시 보내지 않는다. */
public enum DeliveryStatus {
    /** 발송 대상으로 고정됨 */
    PENDING,
    /** 메일 서비스 호출 직전에 기록·커밋 */
    SENDING,
    SENT,
    FAILED
}
