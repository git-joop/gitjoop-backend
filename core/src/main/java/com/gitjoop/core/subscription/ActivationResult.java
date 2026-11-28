package com.gitjoop.core.subscription;

/** 구독 확정(POST) 결과 (F-003). */
public enum ActivationResult {
    /** 활성 상태가 됨 (이미 활성이던 경우 포함) (W4) */
    ACTIVATED,
    /** 만료·무효·모르는 토큰 (W5) */
    INVALID
}
