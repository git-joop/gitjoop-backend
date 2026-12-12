package com.gitjoop.core.view;

import java.util.List;

public record HitView(String label, List<HighlightSpan> spans) {

    public HitView {
        spans = List.copyOf(spans);
    }
}
