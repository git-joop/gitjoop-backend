package com.gitjoop.core.view.admin;

import com.gitjoop.core.port.BatchStartResult;
import com.gitjoop.core.port.PreviewResendResult;
import com.gitjoop.core.port.ReanalyzeResult;

/**
 * 관리 실행 결과 안내 (04-ui-design.md §11.3). 모델 속성 {@code notice}: 리다이렉트 주소의 {@code ?notice=} 값이고,
 * 값이 없거나 모르는 이름이면 null({@link #fromParam}). 결과 enum → 안내는 {@code from} 메서드로 바꾼다
 * (05-tickets.md §10.2). 결과가 {@code NOT_FOUND}면 안내 대신 404이므로 {@code from}이 받지 않는다.
 */
public enum AdminNotice {
    BATCH_STARTED("배치를 시작했어요. 끝나면 상태가 바뀝니다.", true),
    BATCH_ALREADY_RUNNING("이 날짜 배치가 이미 돌고 있어요.", false),
    BATCH_OTHER_DATE_RUNNING("다른 날짜 배치가 돌고 있어요. 끝난 뒤 다시 실행해 주세요.", false),
    BATCH_ALREADY_SENT("이미 발송했거나 발송 중인 날이라 다시 실행하지 않아요.", false),
    BATCH_FUTURE_DATE("오늘 이후 날짜는 실행할 수 없어요.", false),
    REANALYZED("다시 분석했어요.", true),
    REANALYZE_AI_FAILED("AI 분석이 실패해 소개를 바꾸지 않았어요. 실패 이유를 확인해 주세요.", false),
    REANALYZE_COST_LIMIT("그날 AI 비용이 한도를 넘어 실행하지 않았어요.", false),
    REANALYZE_BATCH_RUNNING("이 날짜 배치가 돌고 있어 실행하지 않았어요.", false),
    REANALYZE_NOT_ALLOWED("발송이 끝난 날(발송 끝·발송 놓침)만 다시 분석할 수 있어요.", false),
    REANALYZE_NO_DETAIL("그날 상세 수집이 실패해 다시 분석할 수 없어요.", false),
    PREVIEW_SENT("운영자 주소로 미리보기 메일을 보냈어요.", true),
    PREVIEW_NOT_PREPARED("메일 준비가 끝나지 않은 날이에요.", false),
    PREVIEW_FAILED("미리보기 메일을 보내지 못했어요.", false);

    private final String label;
    private final boolean success;

    AdminNotice(String label, boolean success) {
        this.label = label;
        this.success = success;
    }

    /** 안내 줄 문구. */
    public String label() {
        return label;
    }

    /** 성공이면 초록 계열, 아니면 노랑 계열 안내 줄. */
    public boolean success() {
        return success;
    }

    /** 배치 실행 결과 → 안내. */
    public static AdminNotice from(BatchStartResult result) {
        return switch (result) {
            case STARTED -> BATCH_STARTED;
            case ALREADY_RUNNING -> BATCH_ALREADY_RUNNING;
            case OTHER_DATE_RUNNING -> BATCH_OTHER_DATE_RUNNING;
            case ALREADY_SENT -> BATCH_ALREADY_SENT;
            case FUTURE_DATE -> BATCH_FUTURE_DATE;
        };
    }

    /**
     * 다시 분석 결과 → 안내.
     *
     * @throws IllegalArgumentException {@link ReanalyzeResult#NOT_FOUND} (안내 대신 404)
     */
    public static AdminNotice from(ReanalyzeResult result) {
        return switch (result) {
            case DONE -> REANALYZED;
            case AI_FAILED -> REANALYZE_AI_FAILED;
            case COST_LIMIT -> REANALYZE_COST_LIMIT;
            case BATCH_RUNNING -> REANALYZE_BATCH_RUNNING;
            case NOT_ALLOWED_STATUS -> REANALYZE_NOT_ALLOWED;
            case NO_DETAIL -> REANALYZE_NO_DETAIL;
            case NOT_FOUND -> throw notFound(result);
        };
    }

    /**
     * 미리보기 다시 보내기 결과 → 안내.
     *
     * @throws IllegalArgumentException {@link PreviewResendResult#NOT_FOUND} (안내 대신 404)
     */
    public static AdminNotice from(PreviewResendResult result) {
        return switch (result) {
            case SENT -> PREVIEW_SENT;
            case NOT_PREPARED -> PREVIEW_NOT_PREPARED;
            case FAILED -> PREVIEW_FAILED;
            case NOT_FOUND -> throw notFound(result);
        };
    }

    /** {@code ?notice=} 값 → 안내. 값이 없거나 모르는 이름이면 null. */
    public static AdminNotice fromParam(String value) {
        if (value == null) {
            return null;
        }
        for (AdminNotice notice : values()) {
            if (notice.name().equals(value)) {
                return notice;
            }
        }
        return null;
    }

    private static IllegalArgumentException notFound(Enum<?> result) {
        return new IllegalArgumentException(result + "는 안내가 아니라 404입니다");
    }
}
