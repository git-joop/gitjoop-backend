package com.gitjoop.core.port;

public enum AlertType {
    COLLECT_FAILED("수집 실패"),
    COLLECT_MISSED("수집 놓침"),
    SEND_MISSED("발송 놓침"),
    SEND_INTERRUPTED("발송 중단"),
    AI_COST_LIMIT("AI 비용 한도 도달"),
    ALL_SHORT("전체 소개 0개"),
    STEP_FAILED("단계 실패"),
    REPO_INFO_FAILED("레포 정보 갱신 실패");

    private final String label;

    AlertType(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }
}
