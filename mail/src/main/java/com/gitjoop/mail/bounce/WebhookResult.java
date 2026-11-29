package com.gitjoop.mail.bounce;

/** 웹훅 한 건을 처리한 결과. 응답 코드는 모두 200이고, 로그·테스트에서 구분하는 데만 쓴다. */
public enum WebhookResult {
    /** 구독자를 삭제했다 (영구 반송, 스팸 신고, 일시 반송 연속 기준 도달). */
    DELETED,
    /** 일시 반송 연속 횟수를 1 늘렸다. */
    SOFT_BOUNCE_COUNTED,
    /** 전달됨: 일시 반송 연속 횟수를 0으로 되돌렸다. */
    STREAK_RESET,
    /** 기록만 했다 (그 외 이벤트, 구독자를 찾지 못함, 같은 날 두 번째 일시 반송 등). */
    RECORDED,
    /** 이미 처리한 이벤트 ID라 아무것도 하지 않았다. */
    DUPLICATE
}
