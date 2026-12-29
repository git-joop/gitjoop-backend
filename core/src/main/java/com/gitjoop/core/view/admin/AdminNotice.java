package com.gitjoop.core.view.admin;

import com.gitjoop.core.port.BatchStartResult;
import com.gitjoop.core.port.PreviewResendResult;
import com.gitjoop.core.port.ReanalyzeResult;
import com.gitjoop.core.port.RepoDescriptionRegenerateResult;
import com.gitjoop.core.port.RepoDescriptionRunResult;
import com.gitjoop.core.port.RepoInfoRefreshResult;
import org.jspecify.annotations.Nullable;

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
    REANALYZE_NOT_ANALYZABLE("AI 분석 대상이 아니에요(계속 있거나, 변화 없이 다시 돌아온 저장소).", false),
    PREVIEW_SENT("운영자 주소로 미리보기 메일을 보냈어요.", true),
    PREVIEW_NOT_PREPARED("메일 준비가 끝나지 않은 날이에요.", false),
    PREVIEW_FAILED("미리보기 메일을 보내지 못했어요.", false),
    REPO_INFO_STARTED("저장소 정보 갱신을 맡겼어요. 다른 관리 실행(배치 실행)이 돌고 있으면 그게 끝난 뒤 시작해요. 끝나면 기준일이 바뀝니다.", true),
    REPO_INFO_ALREADY_RUNNING("저장소 정보 갱신이 이미 돌고 있거나 시작을 기다리고 있어요.", false),
    DESCRIBE_STARTED("저장소 설명 작업을 시작했어요.", true),
    DESCRIBE_ALREADY_RUNNING("저장소 설명 작업이 이미 돌고 있어요.", false),
    DESCRIBE_DISABLED("저장소 설명 시작 날짜(gitjoop.describe.since)가 비어 있어 실행하지 않았어요.", false),
    DESCRIPTION_REMADE("저장소 설명을 다시 만들었어요.", true),
    DESCRIPTION_AI_FAILED("AI 호출이 실패해 저장소 설명을 바꾸지 않았어요. 호출 기록을 확인해 주세요.", false),
    DESCRIPTION_COST_LIMIT("오늘 AI 비용이 한도를 넘어 실행하지 않았어요.", false),
    DESCRIPTION_NO_DETAIL("성공한 상세 수집(README)이 없어 만들 수 없어요.", false),
    IMAGE_HIDDEN("저장소 이미지를 숨겼어요.", true),
    IMAGE_SHOWN("저장소 이미지를 다시 보이게 했어요.", true),
    IMAGE_NONE("받아 둔 저장소 이미지가 없어요.", false),
    INQUIRY_CHECKED("문의를 확인함으로 표시했어요.", true),
    INQUIRY_UNCHECKED("문의 확인을 취소했어요.", true),
    CORRECTION_SAVED("분류와 한 문장 설명을 저장했어요.", true),
    CORRECTION_RESET("AI 값으로 되돌렸어요.", true),
    CORRECTION_NO_DESCRIPTION("저장소 설명이 아직 없어 고칠 수 없어요.", false);

    private final String label;
    private final boolean success;

    AdminNotice(String label, boolean success) {
        this.label = label;
        this.success = success;
    }

    public String label() {
        return label;
    }

    public boolean success() {
        return success;
    }

    public static AdminNotice from(BatchStartResult result) {
        return switch (result) {
            case STARTED -> BATCH_STARTED;
            case ALREADY_RUNNING -> BATCH_ALREADY_RUNNING;
            case OTHER_DATE_RUNNING -> BATCH_OTHER_DATE_RUNNING;
            case ALREADY_SENT -> BATCH_ALREADY_SENT;
            case FUTURE_DATE -> BATCH_FUTURE_DATE;
        };
    }

    public static AdminNotice from(ReanalyzeResult result) {
        return switch (result) {
            case DONE -> REANALYZED;
            case AI_FAILED -> REANALYZE_AI_FAILED;
            case COST_LIMIT -> REANALYZE_COST_LIMIT;
            case BATCH_RUNNING -> REANALYZE_BATCH_RUNNING;
            case NOT_ALLOWED_STATUS -> REANALYZE_NOT_ALLOWED;
            case NO_DETAIL -> REANALYZE_NO_DETAIL;
            case NOT_ANALYZABLE -> REANALYZE_NOT_ANALYZABLE;
            case NOT_FOUND -> throw notFound(result);
        };
    }

    public static AdminNotice from(PreviewResendResult result) {
        return switch (result) {
            case SENT -> PREVIEW_SENT;
            case NOT_PREPARED -> PREVIEW_NOT_PREPARED;
            case FAILED -> PREVIEW_FAILED;
            case NOT_FOUND -> throw notFound(result);
        };
    }

    public static AdminNotice from(RepoInfoRefreshResult result) {
        return switch (result) {
            case STARTED -> REPO_INFO_STARTED;
            case ALREADY_RUNNING -> REPO_INFO_ALREADY_RUNNING;
        };
    }

    public static AdminNotice from(RepoDescriptionRunResult result) {
        return switch (result) {
            case STARTED -> DESCRIBE_STARTED;
            case ALREADY_RUNNING -> DESCRIBE_ALREADY_RUNNING;
            case DISABLED -> DESCRIBE_DISABLED;
        };
    }

    public static AdminNotice from(RepoDescriptionRegenerateResult result) {
        return switch (result) {
            case DONE -> DESCRIPTION_REMADE;
            case AI_FAILED -> DESCRIPTION_AI_FAILED;
            case COST_LIMIT -> DESCRIPTION_COST_LIMIT;
            case NO_DETAIL -> DESCRIPTION_NO_DETAIL;
            case ALREADY_RUNNING -> DESCRIBE_ALREADY_RUNNING;
            case DISABLED -> DESCRIBE_DISABLED;
            case NOT_FOUND -> throw notFound(result);
        };
    }

    public static @Nullable AdminNotice fromParam(@Nullable String value) {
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
