package com.gitjoop.core.view.admin;

import java.util.List;

/**
 * A2 날짜 상세 (F-036). 모델 속성 {@code run}.
 *
 * @param summary           A1 행과 같은 값 (행이 없으면 status null, "기록 없음")
 * @param exists            {@code daily_run} 행이 있는지
 * @param repos             그날 소개 행, 순위순
 * @param mailUrl           /admin/runs/{date}/mail. 소개 행이 없으면 null
 * @param previewResendable {@code daily_run.subject}가 있음 (메일 준비 끝)
 * @param batchRunnable     행이 없거나 SENT·SENDING이 아니고, running이 아니고, 날짜가 오늘 이전(오늘 포함, 미래 아님)
 */
public record AdminRunDetailView(
        AdminRunRowView summary,
        boolean exists,
        List<AdminRepoView> repos,
        String mailUrl,
        boolean previewResendable,
        boolean batchRunnable) {

    public boolean hasActions() {
        return batchRunnable || previewResendable;
    }
}
