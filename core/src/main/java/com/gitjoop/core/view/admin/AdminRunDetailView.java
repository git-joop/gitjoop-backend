package com.gitjoop.core.view.admin;

import java.util.List;
import org.jspecify.annotations.Nullable;

public record AdminRunDetailView(
        AdminRunRowView summary,
        boolean exists,
        List<AdminRepoView> repos,
        @Nullable String mailUrl,
        boolean previewResendable,
        boolean batchRunnable) {

    public boolean hasActions() {
        return batchRunnable || previewResendable;
    }
}
