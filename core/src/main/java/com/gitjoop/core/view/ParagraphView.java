package com.gitjoop.core.view;

import java.util.List;

public record ParagraphView(List<InlineSpan> spans) {

    public ParagraphView {
        spans = List.copyOf(spans);
    }
}
