package com.gitjoop.core.view;

import java.util.List;

public record DetailColumnView(String name, List<ParagraphView> lines) {

    public DetailColumnView {
        lines = List.copyOf(lines);
    }
}
