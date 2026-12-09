package com.gitjoop.core.view.admin;

import java.util.List;

/**
 * A1 날짜별 상태 (F-035). 모델 속성 {@code runs}.
 *
 * @param rows       최신순, 최근 60행
 * @param todayValue 실행 폼 날짜 기본값·최댓값 "2026-12-03" (KST 오늘)
 */
public record AdminRunListView(List<AdminRunRowView> rows, String todayValue) {

    public boolean hasRunning() {
        return rows.stream().anyMatch(AdminRunRowView::running);
    }
}
