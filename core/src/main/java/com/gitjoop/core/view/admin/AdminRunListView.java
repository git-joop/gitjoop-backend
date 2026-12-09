package com.gitjoop.core.view.admin;

import java.util.List;

public record AdminRunListView(List<AdminRunRowView> rows, String todayValue) {

    public boolean hasRunning() {
        return rows.stream().anyMatch(AdminRunRowView::running);
    }
}
