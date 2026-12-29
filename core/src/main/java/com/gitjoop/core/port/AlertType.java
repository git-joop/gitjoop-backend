package com.gitjoop.core.port;

public enum AlertType {
    COLLECT_FAILED("수집 실패"),
    COLLECT_MISSED("수집 놓침"),
    SEND_MISSED("발송 놓침"),
    SEND_INTERRUPTED("발송 중단"),
    SEND_FAILED("발송 실패"),
    MAIL_QUOTA_EXCEEDED("메일 한도 초과"),
    AI_COST_LIMIT("AI 비용 한도 도달"),
    ALL_SHORT("전체 소개 0개"),
    STEP_FAILED("단계 실패"),
    REPO_INFO_FAILED("저장소 정보 갱신 실패"),
    DEPLOY_DONE("운영 배포 완료"),
    RESEND_CHECK_FAILED("Resend 연결 확인 실패"),
    DISCORD_CHECK_FAILED("디스코드 연결 확인 실패"),
    INQUIRY_RECEIVED("새 문의");

    private final String label;

    AlertType(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }
}
