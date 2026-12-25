package com.gitjoop.core.view;

import java.util.List;

public record DetailView(int version, List<DetailSectionView> sections) {

    public DetailView {
        sections = List.copyOf(sections);
    }

    public boolean firstParagraphOnly() {
        return version >= 2;
    }
}
