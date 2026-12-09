package com.gitjoop.core.view.admin;

import java.util.List;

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
