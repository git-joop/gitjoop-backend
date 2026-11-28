package com.gitjoop.core.subscription;

/** 구독자 상태. 수신 거부·반송 삭제는 상태가 아니라 행 삭제 (DEC-15). */
public enum SubscriberStatus {
    /** 인증 대기 */
    PENDING,
    /** 인증 완료, 메일 받음 */
    ACTIVE
}
