package com.gitjoop.core.view;

import java.util.List;

public record FlowStepView(String number, String name, List<InlineSpan> description) {

    public FlowStepView {
        description = List.copyOf(description);
    }
}
