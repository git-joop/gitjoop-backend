package com.gitjoop.core.view;

/** 운영자 알림 종류 (02-architecture.md §2.4). */
public enum AlertType {
    COLLECT_FAILED("수집 실패"),
    COLLECT_MISSED("수집 놓침"),
    SEND_MISSED("발송 놓침"),
    SEND_INTERRUPTED("발송 중단"),
    AI_COST_LIMIT("AI 비용 한도 도달");

    private final String label;

    AlertType(String label) {
        this.label = label;
    }

    /** OperatorAlertView.typeLabel에 넣는 기본 문구. */
    public String label() {
        return label;
    }
}
