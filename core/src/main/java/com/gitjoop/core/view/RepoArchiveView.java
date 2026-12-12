package com.gitjoop.core.view;

import java.util.List;
import org.jspecify.annotations.Nullable;

public record RepoArchiveView(
        String countLabel,
        String query,
        String language,
        String sort,
        String category,
        List<ChipView> categories,
        List<OptionView> languages,
        List<OptionView> sorts,
        List<RepoRowView> rows,
        @Nullable PagerView pager,
        boolean empty,
        boolean archiveEmpty,
        String datesUrl) {

    public RepoArchiveView {
        categories = List.copyOf(categories);
        languages = List.copyOf(languages);
        sorts = List.copyOf(sorts);
        rows = List.copyOf(rows);
    }
}
