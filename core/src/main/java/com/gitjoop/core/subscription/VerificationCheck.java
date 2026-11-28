package com.gitjoop.core.subscription;

/** 인증 링크 확인 결과 (F-003). 만료와 모르는 토큰은 구분하지 않는다 (02-architecture.md §6.2). */
public enum VerificationCheck {
    /** "구독 확인" 버튼 화면을 보여줄 수 있음 (W4a) */
    VALID,
    /** 만료·무효·모르는 토큰 (W5) */
    INVALID
}
