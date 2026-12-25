package com.gitjoop.core.view;

import java.util.List;
import org.jspecify.annotations.Nullable;

public record DetailBlockView(
        @Nullable ParagraphView text,
        @Nullable String releaseLabel,
        List<ParagraphView> items,
        List<FlowStepView> steps,
        @Nullable DetailColumnsView columns,
        @Nullable String code) {

    public DetailBlockView {
        items = List.copyOf(items);
        steps = List.copyOf(steps);
    }

    public boolean hasText() {
        return text != null;
    }

    public boolean hasReleaseLabel() {
        return releaseLabel != null;
    }

    public boolean hasItems() {
        return !items.isEmpty();
    }

    public boolean hasSteps() {
        return !steps.isEmpty();
    }

    public boolean hasColumns() {
        return columns != null;
    }

    public boolean hasCode() {
        return code != null;
    }
}
