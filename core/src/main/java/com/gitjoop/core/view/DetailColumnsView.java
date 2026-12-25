package com.gitjoop.core.view;

import java.util.List;
import org.jspecify.annotations.Nullable;

public record DetailColumnsView(
        boolean linked,
        @Nullable ParagraphView caption,
        List<DetailColumnView> columns,
        @Nullable ParagraphView result) {

    public DetailColumnsView {
        columns = List.copyOf(columns);
    }

    public boolean three() {
        return columns.size() >= 3;
    }
}
