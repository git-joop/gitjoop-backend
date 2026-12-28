package com.gitjoop.core.view;

import java.util.List;
import org.jspecify.annotations.Nullable;

public record ArchiveListView(
        List<ArchiveMonthView> months,
        @Nullable String selectedMonth,
        @Nullable ArchiveMonthLinkView olderMonth,
        @Nullable ArchiveMonthLinkView newerMonth,
        String repoArchiveUrl) {

    public boolean hasMonthNav() {
        return olderMonth != null || newerMonth != null;
    }
}
